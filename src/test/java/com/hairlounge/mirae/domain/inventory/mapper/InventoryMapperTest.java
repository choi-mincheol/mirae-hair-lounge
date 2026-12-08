package com.hairlounge.mirae.domain.inventory.mapper;

import com.hairlounge.mirae.domain.inventory.domain.InventorySortColumn;
import com.hairlounge.mirae.domain.inventory.dto.InventoryResponse;
import com.hairlounge.mirae.domain.inventory.dto.InventoryValuationResponse;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link InventoryMapper} 테스트 — 재고 행 생성, 현황 검색(검색어·카테고리·미달·삭제 제외·정렬·페이지), 상세, 잠금 조회 (T05-01),
 * 입고·조정용 잠금·삭제 여부·수량 변경 (T05-02).
 *
 * <p>DB 는 테스트 클래스 간 공유되므로 테스트마다 새 카테고리를 만들고 그 카테고리로 조회 범위를 좁힌다 (S-033). 각 테스트는 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class InventoryMapperTest {

    private static final long ACTOR = 1L;
    private static final Sort<InventorySortColumn> BY_CODE = new Sort<>(InventorySortColumn.SKU_CODE, SortDirection.ASC);

    @Autowired
    private InventoryMapper mapper;
    @Autowired
    private SqlSessionTemplate sqlSession;
    @Autowired
    private JdbcTemplate jdbc;

    /** 이 테스트 전용 카테고리 */
    private long categoryId;
    /** 이 테스트 전용 코드 접두어 (영문 대문자 4자) */
    private String prefix;

    @BeforeEach
    void setUp() {
        prefix = randomLetters(4);
        categoryId = jdbc.queryForObject("INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, randomLetters(5), "재고매퍼" + UUID.randomUUID());
    }

    @Test
    @DisplayName("재고 행 생성: 수량 0·최근 입고 없음 → 상세에 옵션·상품·카테고리·단위·안전재고·판매 상태·판매가가 함께 나온다 (기본 옵션은 옵션명 null)")
    void insertInitialAndFind() {
        long productId = product(prefix + "-0001", "기본 옵션 상품", ProductUnit.BOX);
        long skuId = sku(productId, prefix + "-0001", null, 4, 0);

        assertThat(mapper.insertInitial(skuId, ACTOR)).isEqualTo(1);

        InventoryResponse found = mapper.findBySkuId(skuId).orElseThrow();
        assertThat(found.skuId()).isEqualTo(skuId);
        assertThat(found.skuCode()).isEqualTo(prefix + "-0001");
        assertThat(found.productId()).isEqualTo(productId);
        assertThat(found.productCode()).isEqualTo(prefix + "-0001");
        assertThat(found.productName()).isEqualTo("기본 옵션 상품");
        assertThat(found.optionName()).isNull();
        assertThat(found.categoryId()).isEqualTo(categoryId);
        assertThat(found.categoryName()).startsWith("재고매퍼");
        assertThat(found.unit()).isEqualTo(ProductUnit.BOX);
        assertThat(found.quantity()).isZero();
        assertThat(found.safetyStock()).isEqualTo(4);
        assertThat(found.belowSafety()).isTrue(); // 0 < 4
        assertThat(found.lastInboundAt()).isNull();
        assertThat(found.skuStatus()).isEqualTo(SkuStatus.ON_SALE);
        assertThat(found.salePrice()).isEqualByComparingTo("9000");
        assertThat(jdbc.queryForObject("SELECT updated_by FROM inventory WHERE sku_id = ?", Long.class, skuId)).isEqualTo(ACTOR);
    }

    @Test
    @DisplayName("현황: 삭제된 옵션·삭제된 상품의 옵션은 빠지고, 판매중지 옵션은 나온다 (목록·건수·상세 모두)")
    void excludesDeletedIncludesStopped() {
        long live = product(prefix + "-0001", "살아있는 상품", ProductUnit.EA);
        long onSale = stocked(live, prefix + "-0001-01", "6N", 0, 0, 3);
        long stopped = stocked(live, prefix + "-0001-02", "7N", 1, 0, 2);
        jdbc.update("UPDATE product_sku SET status = 'STOPPED' WHERE sku_id = ?", stopped);
        long deletedSku = stocked(live, prefix + "-0001-03", "8N", 2, 0, 0);
        jdbc.update("UPDATE product_sku SET is_deleted = TRUE, deleted_at = now() WHERE sku_id = ?", deletedSku);
        long gone = product(prefix + "-0002", "삭제된 상품", ProductUnit.EA);
        long goneSku = stocked(gone, prefix + "-0002", null, 0, 0, 0);
        jdbc.update("UPDATE product SET is_deleted = TRUE, deleted_at = now() WHERE product_id = ?", gone);

        InventorySearchCondition cond = new InventorySearchCondition(null, categoryId, false);

        assertThat(mapper.search(cond, BY_CODE, 20, 0)).extracting(InventoryResponse::skuId).containsExactly(onSale, stopped);
        assertThat(mapper.search(cond, BY_CODE, 20, 0)).extracting(InventoryResponse::skuStatus)
                .containsExactly(SkuStatus.ON_SALE, SkuStatus.STOPPED);
        assertThat(mapper.count(cond)).isEqualTo(2);
        assertThat(mapper.findBySkuId(deletedSku)).isEmpty();
        assertThat(mapper.findBySkuId(goneSku)).isEmpty();
    }

    @Test
    @DisplayName("안전재고 미달 필터: 현재고 < 안전재고 인 옵션만 (같으면 미달 아님, 안전재고 0 이면 미달 아님) — 미달 여부 칸도 같은 기준")
    void belowSafetyFilter() {
        long productId = product(prefix + "-0001", "염모제", ProductUnit.EA);
        long below = stocked(productId, prefix + "-0001-01", "6N", 0, 10, 3);
        long equal = stocked(productId, prefix + "-0001-02", "7N", 1, 5, 5);
        long zeroSafety = stocked(productId, prefix + "-0001-03", "8N", 2, 0, 0);

        assertThat(mapper.search(new InventorySearchCondition(null, categoryId, true), BY_CODE, 20, 0))
                .extracting(InventoryResponse::skuId).containsExactly(below);
        assertThat(mapper.count(new InventorySearchCondition(null, categoryId, true))).isEqualTo(1);
        assertThat(mapper.search(new InventorySearchCondition(null, categoryId, false), BY_CODE, 20, 0))
                .extracting(InventoryResponse::skuId, InventoryResponse::belowSafety)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(below, true),
                        org.assertj.core.groups.Tuple.tuple(equal, false),
                        org.assertj.core.groups.Tuple.tuple(zeroSafety, false));
    }

    @Test
    @DisplayName("검색어: 상품명·상품코드·옵션명·옵션 코드 부분 일치(대소문자 무시), LIKE 특수문자는 글자 그대로")
    void keywordSearch() {
        long a = product(prefix + "-0001", "웨이브 파마약 100%", ProductUnit.EA);
        long b = product(prefix + "-0002", "커트 가위", ProductUnit.EA);
        long a1 = stocked(a, prefix + "-0001-01", "약산성", 0, 0, 0);
        long b1 = stocked(b, prefix + "-0002-01", "6.0inch", 0, 0, 0);
        long b2 = stocked(b, prefix + "-0002-02", "Left 5.5", 1, 0, 0);

        assertThat(searchIds("파마")).containsExactly(a1);
        assertThat(searchIds("100\\%")).containsExactly(a1);           // 이스케이프된 % = 글자 %
        assertThat(searchIds(prefix.toLowerCase() + "-0002")).containsExactly(b1, b2); // 상품코드·옵션 코드
        assertThat(searchIds("INCH")).containsExactly(b1);              // 옵션명, 대소문자 무시
        assertThat(searchIds("0002-02")).containsExactly(b2);           // 옵션 코드
        assertThat(searchIds("없는말")).isEmpty();
    }

    @Test
    @DisplayName("정렬·페이지: 현재고 내림차순 / 상품명 오름차순(같은 상품은 옵션 순서) / 옵션 코드 + LIMIT·OFFSET")
    void sortAndPaging() {
        long beta = product(prefix + "-0001", "나 상품", ProductUnit.EA);
        long alpha = product(prefix + "-0002", "가 상품", ProductUnit.EA);
        long beta1 = stocked(beta, prefix + "-0001-01", "B1", 1, 0, 5);
        long beta2 = stocked(beta, prefix + "-0001-02", "B2", 0, 0, 1);
        long alpha1 = stocked(alpha, prefix + "-0002-01", "A1", 0, 0, 9);
        InventorySearchCondition cond = new InventorySearchCondition(null, categoryId, false);

        assertThat(mapper.search(cond, new Sort<>(InventorySortColumn.QUANTITY, SortDirection.DESC), 20, 0))
                .extracting(InventoryResponse::skuId).containsExactly(alpha1, beta1, beta2);
        // 상품명 가 → 나, 같은 상품 안은 표시 순서(sort_order: B2=0, B1=1)
        assertThat(mapper.search(cond, new Sort<>(InventorySortColumn.PRODUCT_NAME, SortDirection.ASC), 20, 0))
                .extracting(InventoryResponse::skuId).containsExactly(alpha1, beta2, beta1);
        assertThat(mapper.search(cond, BY_CODE, 2, 0)).extracting(InventoryResponse::skuId).containsExactly(beta1, beta2);
        assertThat(mapper.search(cond, BY_CODE, 2, 2)).extracting(InventoryResponse::skuId).containsExactly(alpha1);
    }

    @Test
    @DisplayName("잠금 조회: 요청 순서와 상관없이 옵션 ID 오름차순으로 옵션 코드·수량을 돌려준다 (교착 방지 순서)")
    void lockBySkuIds() {
        long productId = product(prefix + "-0001", "염모제", ProductUnit.EA);
        long first = stocked(productId, prefix + "-0001-01", "6N", 0, 0, 0);
        long second = stocked(productId, prefix + "-0001-02", "7N", 1, 0, 4);

        assertThat(mapper.lockBySkuIds(List.of(second, first)))
                .containsExactly(new InventoryStock(first, prefix + "-0001-01", 0), new InventoryStock(second, prefix + "-0001-02", 4));
    }

    @Test
    @DisplayName("입고·조정용(T05-02): 재고 행 잠금은 현재고만 읽고 삭제 여부와 상관없다 / 재고 행 없으면 빈 값 / 삭제 여부는 옵션·상품 각각 확인")
    void lockQuantityAndActive() {
        long productId = product(prefix + "-0001", "염모제", ProductUnit.EA);
        long live = stocked(productId, prefix + "-0001-01", "6N", 0, 0, 7);
        long deletedSku = stocked(productId, prefix + "-0001-02", "7N", 1, 0, 2);
        jdbc.update("UPDATE product_sku SET is_deleted = TRUE, deleted_at = now() WHERE sku_id = ?", deletedSku);
        long noRow = sku(productId, prefix + "-0001-03", "8N", 0, 2);

        assertThat(mapper.lockQuantity(live)).contains(7);
        assertThat(mapper.lockQuantity(deletedSku)).contains(2);
        assertThat(mapper.lockQuantity(noRow)).isEmpty();
        assertThat(mapper.isActiveSku(live)).isTrue();
        assertThat(mapper.isActiveSku(deletedSku)).isFalse();

        jdbc.update("UPDATE product SET is_deleted = TRUE, deleted_at = now() WHERE product_id = ?", productId);
        assertThat(mapper.isActiveSku(live)).as("상품이 삭제되면 옵션도 쓸 수 없다").isFalse();
    }

    @Test
    @DisplayName("수량 변경(T05-02): 입고면 최근 입고 일시·변동 일시·변동자까지, 조정이면 최근 입고 일시는 그대로")
    void updateQuantity() {
        long productId = product(prefix + "-0001", "염모제", ProductUnit.EA);
        long skuId = stocked(productId, prefix + "-0001-01", "6N", 0, 0, 0);
        OffsetDateTime inboundAt = OffsetDateTime.of(2026, 12, 3, 1, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime adjustAt = inboundAt.plusHours(2);

        assertThat(mapper.updateQuantity(skuId, 20, true, inboundAt, 7L)).isEqualTo(1);
        assertThat(mapper.updateQuantity(skuId, 18, false, adjustAt, 8L)).isEqualTo(1);

        InventoryResponse found = mapper.findBySkuId(skuId).orElseThrow();
        assertThat(found.quantity()).isEqualTo(18);
        assertThat(found.lastInboundAt()).isEqualTo(inboundAt);
        assertThat(jdbc.queryForObject("SELECT updated_by FROM inventory WHERE sku_id = ?", Long.class, skuId)).isEqualTo(8L);
        assertThat(jdbc.queryForObject("SELECT updated_at = ? FROM inventory WHERE sku_id = ?", Boolean.class, adjustAt, skuId)).isTrue();
    }

    @Test
    @DisplayName("재고 금액(T05-04): 현재고 × 매입가 합계와 재고 있는 옵션 수 — 판매중지 포함, 재고 0·삭제 옵션·삭제 상품은 빠진다 (공유 DB 라 전후 차이로 확인)")
    void valuation() {
        InventoryValuationResponse before = mapper.valuation();
        long productId = product(prefix + "-0001", "염모제", ProductUnit.EA);
        long a = stocked(productId, prefix + "-0001-01", "6N", 0, 0, 3);
        long b = stocked(productId, prefix + "-0001-02", "7N", 1, 0, 2);
        long zero = stocked(productId, prefix + "-0001-03", "8N", 2, 0, 0);
        jdbc.update("UPDATE product_sku SET purchase_price = 5000 WHERE sku_id = ?", a);
        jdbc.update("UPDATE product_sku SET purchase_price = 12000, status = 'STOPPED' WHERE sku_id = ?", b);
        jdbc.update("UPDATE product_sku SET purchase_price = 99999 WHERE sku_id = ?", zero);

        InventoryValuationResponse after = mapper.valuation();
        assertThat(after.totalValue().subtract(before.totalValue())).isEqualByComparingTo(new BigDecimal("39000")); // 3×5000 + 2×12000
        assertThat(after.stockedSkuCount() - before.stockedSkuCount()).isEqualTo(2);

        // JdbcTemplate 변경은 MyBatis 1차 캐시를 비우지 않는다 → 같은 조회를 다시 부르기 전에 비운다 (S-043, 04-testing.md)
        jdbc.update("UPDATE product_sku SET is_deleted = TRUE, deleted_at = now() WHERE sku_id = ?", a);
        sqlSession.clearCache();
        assertThat(mapper.valuation().totalValue().subtract(before.totalValue())).isEqualByComparingTo(new BigDecimal("24000"));
        jdbc.update("UPDATE product SET is_deleted = TRUE, deleted_at = now() WHERE product_id = ?", productId);
        sqlSession.clearCache();
        assertThat(mapper.valuation()).isEqualTo(before);
    }

    // ===== 도우미 =====

    private List<Long> searchIds(String keywordPattern) {
        return mapper.search(new InventorySearchCondition(keywordPattern, categoryId, false), BY_CODE, 20, 0).stream()
                .map(InventoryResponse::skuId).toList();
    }

    private long product(String code, String name, ProductUnit unit) {
        return jdbc.queryForObject("INSERT INTO product (product_code, category_id, product_name, unit) VALUES (?, ?, ?, ?) RETURNING product_id",
                Long.class, code, categoryId, name, unit.name());
    }

    private long sku(long productId, String code, String optionName, int safetyStock, int sortOrder) {
        return jdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, option_name, sale_price, safety_stock, sort_order) "
                + "VALUES (?, ?, ?, 9000, ?, ?) RETURNING sku_id", Long.class, productId, code, optionName, safetyStock, sortOrder);
    }

    /** 옵션 + 재고 행 (수량 지정) */
    private long stocked(long productId, String code, String optionName, int sortOrder, int safetyStock, int quantity) {
        long skuId = sku(productId, code, optionName, safetyStock, sortOrder);
        mapper.insertInitial(skuId, ACTOR);
        jdbc.update("UPDATE inventory SET quantity = ? WHERE sku_id = ?", quantity, skuId);
        return skuId;
    }

    private static String randomLetters(int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) {
            sb.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        return sb.toString();
    }
}
