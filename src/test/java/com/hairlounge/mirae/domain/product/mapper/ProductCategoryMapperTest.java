package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.dto.ProductCategoryResponse;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link ProductCategoryMapper} 테스트 — 실제 PostgreSQL. (T03-01)
 *
 * <p>DB 는 테스트 클래스 간 공유된다 — 다른 테스트가 만든 카테고리가 있을 수 있으므로 무작위 코드·이름으로 내 데이터만 확인한다 (S-033).
 * 각 테스트는 끝나면 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class ProductCategoryMapperTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.UTC);

    @Autowired
    private ProductCategoryMapper mapper;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("등록하면 생성 ID 가 채워지고, 상세에 코드·이름·정렬·사용 여부(기본 사용)·상품 수 0 이 보인다")
    void insertAndFind() {
        String code = ProductSchemaTest.randomCode();
        ProductCategoryInsertParam param = new ProductCategoryInsertParam(code, "등록" + UUID.randomUUID(), 15, 7L);

        assertThat(mapper.insert(param)).isEqualTo(1);
        ProductCategoryResponse found = mapper.findById(param.getCategoryId()).orElseThrow();

        assertThat(found.categoryCode()).isEqualTo(code);
        assertThat(found.categoryName()).isEqualTo(param.getCategoryName());
        assertThat(found.sortOrder()).isEqualTo(15);
        assertThat(found.active()).isTrue();
        assertThat(found.productCount()).isZero();
        assertThat(found.createdAt()).isNotNull();
        assertThat(jdbc.queryForObject("SELECT created_by FROM product_category WHERE category_id = ?", Long.class,
                param.getCategoryId())).isEqualTo(7L);
    }

    @Test
    @DisplayName("없는 카테고리 조회는 빈 Optional")
    void findMissing() {
        assertThat(mapper.findById(-1L)).isEmpty();
    }

    @Test
    @DisplayName("목록: 정렬 순서 → 이름 순, active=true 면 사용 안 함 카테고리는 빠진다")
    void listOrderAndActiveFilter() {
        String prefix = "목록" + UUID.randomUUID().toString().substring(0, 8);
        long b = insert(prefix + "-나", 5);
        long a = insert(prefix + "-가", 5);
        long c = insert(prefix + "-다", 1);
        mapper.update(c, prefix + "-다", 1, false, NOW, 1L);

        List<Long> all = mine(mapper.findAll(false), prefix);
        List<Long> activeOnly = mine(mapper.findAll(true), prefix);

        assertThat(all).containsExactly(c, a, b);
        assertThat(activeOnly).containsExactly(a, b);
    }

    @Test
    @DisplayName("상품 수: 응답의 productCount 는 삭제되지 않은 상품만, countAllProducts 는 삭제된 상품까지 센다")
    void productCounts() {
        long categoryId = insert("상품수" + UUID.randomUUID(), 0);
        insertProduct(categoryId, false);
        insertProduct(categoryId, true);

        assertThat(mapper.findById(categoryId).orElseThrow().productCount()).isEqualTo(1);
        assertThat(mapper.countAllProducts(categoryId)).isEqualTo(2);
    }

    @Test
    @DisplayName("코드·이름 존재 확인 — 이름 확인은 수정 대상 자신을 뺄 수 있다")
    void existsChecks() {
        String code = ProductSchemaTest.randomCode();
        String name = "존재" + UUID.randomUUID();
        ProductCategoryInsertParam param = new ProductCategoryInsertParam(code, name, 0, null);
        mapper.insert(param);

        assertThat(mapper.existsByCode(code)).isTrue();
        assertThat(mapper.existsByCode("Q")).isFalse(); // 1자 코드는 CHECK 제약상 존재할 수 없다
        assertThat(mapper.existsByName(name, null)).isTrue();
        assertThat(mapper.existsByName(name, param.getCategoryId())).isFalse();
        assertThat(mapper.existsByName("없는" + UUID.randomUUID(), null)).isFalse();
    }

    @Test
    @DisplayName("수정: 이름·정렬·사용 여부·수정자만 바뀌고 코드는 그대로, 없는 ID 는 0건")
    void update() {
        String code = ProductSchemaTest.randomCode();
        ProductCategoryInsertParam param = new ProductCategoryInsertParam(code, "수정전" + UUID.randomUUID(), 3, 1L);
        mapper.insert(param);
        String newName = "수정후" + UUID.randomUUID();

        assertThat(mapper.update(param.getCategoryId(), newName, 9, false, NOW, 2L)).isEqualTo(1);
        ProductCategoryResponse found = mapper.findById(param.getCategoryId()).orElseThrow();

        assertThat(found.categoryCode()).isEqualTo(code);
        assertThat(found.categoryName()).isEqualTo(newName);
        assertThat(found.sortOrder()).isEqualTo(9);
        assertThat(found.active()).isFalse();
        assertThat(found.updatedAt()).isAtSameInstantAs(NOW);
        assertThat(jdbc.queryForObject("SELECT updated_by FROM product_category WHERE category_id = ?", Long.class,
                param.getCategoryId())).isEqualTo(2L);
        assertThat(mapper.update(-1L, newName + "x", 1, true, NOW, 2L)).isZero();
    }

    @Test
    @DisplayName("같은 코드로 등록하면 DuplicateKeyException — 메시지에 위반한 제약 이름이 담긴다 (서비스가 코드/이름 중복을 구분하는 근거)")
    void duplicateCodeNamesConstraint() {
        String code = ProductSchemaTest.randomCode();
        mapper.insert(new ProductCategoryInsertParam(code, "원본" + UUID.randomUUID(), 0, null));

        assertThatThrownBy(() -> mapper.insert(new ProductCategoryInsertParam(code, "복제" + UUID.randomUUID(), 0, null)))
                .isInstanceOf(DuplicateKeyException.class)
                .satisfies(e -> assertThat(((DuplicateKeyException) e).getMostSpecificCause().getMessage())
                        .contains("uk_product_category_code"));
    }

    @Test
    @DisplayName("삭제: 상품 없으면 1건 삭제, 상품이 있으면 DataIntegrityViolationException (FK)")
    void delete() {
        long empty = insert("삭제" + UUID.randomUUID(), 0);
        long used = insert("사용중" + UUID.randomUUID(), 0);
        insertProduct(used, true);

        assertThat(mapper.delete(empty)).isEqualTo(1);
        assertThat(mapper.findById(empty)).isEmpty();
        assertThatThrownBy(() -> mapper.delete(used)).isInstanceOf(DataIntegrityViolationException.class);
    }

    private long insert(String name, int sortOrder) {
        ProductCategoryInsertParam param = new ProductCategoryInsertParam(ProductSchemaTest.randomCode(), name, sortOrder, null);
        mapper.insert(param);
        return param.getCategoryId();
    }

    private void insertProduct(long categoryId, boolean deleted) {
        String code = "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
        jdbc.update("INSERT INTO product (product_code, category_id, product_name, is_deleted, deleted_at) "
                + "VALUES (?, ?, '상품', ?, CASE WHEN ? THEN now() END)", code, categoryId, deleted, deleted);
    }

    /** 목록에서 이 테스트가 만든 카테고리 ID 만 순서대로 */
    private static List<Long> mine(List<ProductCategoryResponse> rows, String prefix) {
        return rows.stream().filter(r -> r.categoryName().startsWith(prefix)).map(ProductCategoryResponse::categoryId).toList();
    }
}
