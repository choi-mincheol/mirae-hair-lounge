package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.ProductSortColumn;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ProductMapper}·{@link ProductSkuMapper}·{@link ProductCategoryMapper#nextProductSeq} 테스트 — 실제 PostgreSQL. (T03-02)
 *
 * <p>DB 는 테스트 클래스 간 공유된다 — 테스트마다 무작위 카테고리를 만들어 그 카테고리로만 조회한다 (S-033). 각 테스트는 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class ProductMapperTest {

    private static final Sort<ProductSortColumn> BY_CODE = new Sort<>(ProductSortColumn.PRODUCT_CODE, SortDirection.ASC);

    @Autowired
    private ProductMapper productMapper;
    @Autowired
    private ProductSkuMapper skuMapper;
    @Autowired
    private ProductCategoryMapper categoryMapper;
    @Autowired
    private JdbcTemplate jdbc;

    private long categoryId;
    private String categoryCode;

    @BeforeEach
    void category() {
        categoryCode = ProductSchemaTest.randomCode();
        ProductCategoryInsertParam param = new ProductCategoryInsertParam(categoryCode, "상품테스트" + UUID.randomUUID(), 0, null);
        categoryMapper.insert(param);
        categoryId = param.getCategoryId();
    }

    @Test
    @DisplayName("상품코드 채번: 같은 트랜잭션에서 여러 번 불러도 1, 2, 3 으로 올라간다 (MyBatis 1차 캐시에 막히지 않음 — S-043), 없는 카테고리는 null")
    void nextProductSeq() {
        assertThat(categoryMapper.nextProductSeq(categoryId)).isEqualTo(1);
        assertThat(categoryMapper.nextProductSeq(categoryId)).isEqualTo(2);
        assertThat(categoryMapper.nextProductSeq(categoryId)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT last_product_seq FROM product_category WHERE category_id = ?", Integer.class,
                categoryId)).isEqualTo(3);
        assertThat(categoryMapper.nextProductSeq(-1L)).isNull();
    }

    @Test
    @DisplayName("등록 → 상세: 상품 정보·카테고리 코드/이름·채번 순번이 저장되고, 옵션은 정렬 순서대로·기본값(판매중)으로 읽힌다")
    void insertAndFind() {
        long productId = product("OO 염모제", "OO코스메틱");
        sku(productId, code("-02"), "7N", 1);
        sku(productId, code("-01"), "6N", 0);

        ProductRow row = productMapper.findById(productId).orElseThrow();
        List<ProductSkuRow> skus = skuMapper.findByProductIds(List.of(productId));

        assertThat(row.productCode()).isEqualTo(categoryCode + "-0001");
        assertThat(row.categoryCode()).isEqualTo(categoryCode);
        assertThat(row.categoryName()).startsWith("상품테스트");
        assertThat(row.unit()).isEqualTo(ProductUnit.BOTTLE);
        assertThat(row.spec()).isEqualTo("80g");
        assertThat(jdbc.queryForObject("SELECT last_sku_seq FROM product WHERE product_id = ?", Integer.class, productId))
                .isEqualTo(2);
        assertThat(skus).extracting(ProductSkuRow::optionName).containsExactly("6N", "7N");
        assertThat(skus.getFirst().status()).isEqualTo(SkuStatus.ON_SALE);
        assertThat(skus.getFirst().purchasePrice()).isEqualByComparingTo("6000");
        assertThat(skus.getFirst().salePrice()).isEqualByComparingTo("9000");
        assertThat(skus.getFirst().safetyStock()).isEqualTo(5);
    }

    @Test
    @DisplayName("삭제된 상품은 상세·목록에서 빠지고, 삭제된 옵션은 옵션 목록에서 빠진다")
    void deletedExcluded() {
        long alive = product("살아있는상품", null);
        long deleted = product("삭제된상품", null);
        long skuAlive = sku(alive, code("-01"), "6N", 0);
        long skuDeleted = sku(alive, code("-02"), "7N", 1);
        jdbc.update("UPDATE product SET is_deleted = TRUE, deleted_at = now() WHERE product_id = ?", deleted);
        jdbc.update("UPDATE product_sku SET is_deleted = TRUE, deleted_at = now() WHERE sku_id = ?", skuDeleted);

        assertThat(productMapper.findById(deleted)).isEmpty();
        assertThat(mine(cond(null, null))).containsExactly(alive);
        assertThat(productMapper.count(cond(null, null))).isEqualTo(1);
        assertThat(skuMapper.findByProductIds(List.of(alive))).extracting(ProductSkuRow::skuId).containsExactly(skuAlive);
    }

    @Test
    @DisplayName("검색어: 상품명·상품코드·브랜드·옵션명·옵션 코드 부분 일치(대소문자 무시), 삭제된 옵션의 이름으로는 찾지 않는다")
    void keywordSearch() {
        long dye = product("OO 염모제", "모던코스");
        sku(dye, code("-01"), "7N", 0);
        long scissors = product("커트 가위", "가위장인");
        sku(scissors, code(""), null, 0);
        long stale = product("옛날상품", null);
        long staleSku = sku(stale, code("-01"), "Q9Z", 0);
        jdbc.update("UPDATE product_sku SET is_deleted = TRUE, deleted_at = now() WHERE sku_id = ?", staleSku);

        assertThat(mine(kw("염모"))).containsExactly(dye);
        assertThat(mine(kw("7n"))).containsExactly(dye);
        assertThat(mine(kw("장인"))).containsExactly(scissors);
        assertThat(mine(kw(categoryCode.toLowerCase() + "-0002"))).containsExactly(scissors);
        assertThat(mine(kw("Q9Z"))).isEmpty();
    }

    @Test
    @DisplayName("검색어의 _ 와 % 는 글자 그대로 찾는다 (와일드카드 아님 — S-018)")
    void keywordEscaped() {
        long underscore = product("A_B 상품", null);
        long other = product("AXB 상품", null);

        assertThat(mine(kw("A_B"))).containsExactly(underscore);
        assertThat(mine(kw("%"))).isEmpty();
        assertThat(other).isPositive();
    }

    @Test
    @DisplayName("상태 필터: ON_SALE = 판매중 옵션이 하나라도 있는 상품, STOPPED = 판매중 옵션이 없는 상품")
    void statusFilter() {
        long mixed = product("일부중지", null);
        sku(mixed, code("-01"), "6N", 0);
        long stoppedSku = sku(mixed, code("-02"), "7N", 1);
        long allStopped = product("전부중지", null);
        long only = sku(allStopped, code(""), null, 0);
        jdbc.update("UPDATE product_sku SET status = 'STOPPED' WHERE sku_id IN (?, ?)", stoppedSku, only);

        assertThat(mine(new ProductSearchCondition(null, categoryId, SkuStatus.ON_SALE))).containsExactly(mixed);
        assertThat(mine(new ProductSearchCondition(null, categoryId, SkuStatus.STOPPED))).containsExactly(allStopped);
    }

    @Test
    @DisplayName("정렬: 상품명 내림차순·상품코드 오름차순, 페이지(limit/offset)")
    void sortAndPage() {
        long a = product("가 상품", null);
        long b = product("나 상품", null);
        long c = product("다 상품", null);

        assertThat(productMapper.search(cond(null, null), new Sort<>(ProductSortColumn.PRODUCT_NAME, SortDirection.DESC), 10, 0))
                .extracting(ProductRow::productId).containsExactly(c, b, a);
        assertThat(productMapper.search(cond(null, null), BY_CODE, 2, 1)).extracting(ProductRow::productId).containsExactly(b, c);
    }

    @Test
    @DisplayName("코드 존재 확인은 삭제된 상품·옵션까지 본다 (코드 재사용 금지)")
    void existsIncludesDeleted() {
        long productId = product("삭제예정", null);
        long skuId = sku(productId, code("-01"), "6N", 0);
        String productCode = categoryCode + "-0001";
        jdbc.update("UPDATE product_sku SET is_deleted = TRUE, deleted_at = now() WHERE sku_id = ?", skuId);
        jdbc.update("UPDATE product SET is_deleted = TRUE, deleted_at = now() WHERE product_id = ?", productId);

        assertThat(productMapper.existsByCode(productCode)).isTrue();
        assertThat(skuMapper.existsByCode(productCode + "-01")).isTrue();
        assertThat(productMapper.existsByCode(categoryCode + "-9999")).isFalse();
        assertThat(skuMapper.existsByCode(productCode + "-99")).isFalse();
    }

    // ===== 도우미 =====

    /** 이 테스트 카테고리에 상품을 만든다 — 코드는 채번(카테고리코드-0001, -0002 …) */
    private long product(String name, String brand) {
        String code = categoryCode + "-" + String.format("%04d", categoryMapper.nextProductSeq(categoryId));
        ProductInsertParam param = new ProductInsertParam(code, categoryId, name, brand, "80g", ProductUnit.BOTTLE, null, 2, 1L);
        productMapper.insert(param);
        return param.getProductId();
    }

    private long sku(long productId, String skuCode, String optionName, int sortOrder) {
        ProductSkuInsertParam param = new ProductSkuInsertParam(productId, skuCode, optionName, new BigDecimal("6000"),
                new BigDecimal("9000"), 5, sortOrder, 1L);
        skuMapper.insert(param);
        return param.getSkuId();
    }

    /** 가장 최근 상품코드 + 접미사 (옵션 코드) */
    private String code(String suffix) {
        String productCode = jdbc.queryForObject(
                "SELECT product_code FROM product WHERE category_id = ? ORDER BY product_id DESC LIMIT 1", String.class, categoryId);
        return productCode + suffix;
    }

    private ProductSearchCondition cond(String keyword, SkuStatus status) {
        return new ProductSearchCondition(LikePattern.escape(keyword), categoryId, status);
    }

    private ProductSearchCondition kw(String keyword) {
        return cond(keyword, null);
    }

    private List<Long> mine(ProductSearchCondition condition) {
        return productMapper.search(condition, BY_CODE, 100, 0).stream().map(ProductRow::productId).toList();
    }
}
