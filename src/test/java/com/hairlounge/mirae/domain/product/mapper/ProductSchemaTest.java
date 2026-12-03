package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.support.db.EmbeddedPostgresTestDatabase;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V3 스키마(product_category, product, product_sku) 제약·기본값·초기 데이터·권한 테스트. (T03-01, 명세: docs/tables/*.md)
 *
 * <p>DB 제약은 앱 코드가 실수해도 잘못된 데이터가 들어가지 않게 하는 마지막 방어선이다.
 * 앱 실행 계정(mirae_app)으로 직접 SQL 을 실행해 운영과 같은 권한에서 검증한다. 각 테스트는 끝나면 롤백된다.
 * DB 는 테스트 클래스 간 공유되므로 코드·이름은 매번 무작위로 만든다 (S-033).</p>
 *
 * <p>PostgreSQL 은 한 문장이 실패하면 그 트랜잭션의 이후 문장을 모두 거부한다. 그래서 실패를 기대하는 문장은
 * {@link #failureState} 로 세이브포인트(중첩 트랜잭션) 안에서 실행해, 한 테스트에서 여러 제약을 이어서 확인한다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class ProductSchemaTest {

    /** PostgreSQL 오류 코드 */
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String STRING_TOO_LONG = "22001";
    private static final String FOREIGN_KEY_VIOLATION = "23503";

    @Autowired
    private JdbcTemplate appJdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    // ===== 적용·초기 데이터 =====

    @Test
    @DisplayName("V3 는 마이그레이션 계정으로 성공 적용되었고, 테이블 3개의 소유자는 mirae_owner 이다")
    void v3AppliedAndOwnedByOwner() {
        JdbcTemplate owner = new JdbcTemplate(EmbeddedPostgresTestDatabase.get().ownerDataSource());

        assertThat(owner.queryForObject(
                "SELECT success FROM mirae.flyway_schema_history WHERE version = '3'", Boolean.class)).isTrue();
        assertThat(owner.queryForList(
                "SELECT tableowner FROM pg_tables WHERE schemaname = 'mirae' "
                        + "AND tablename IN ('product_category', 'product', 'product_sku')", String.class))
                .hasSize(3)
                .containsOnly("mirae_owner");
    }

    @Test
    @DisplayName("기본 카테고리 8개가 정해진 코드·이름·정렬 순서로 들어 있고, 모두 사용 중·채번 번호 0 이다")
    void defaultCategoriesSeeded() {
        List<Map<String, Object>> rows = appJdbc.queryForList(
                "SELECT category_code, category_name, sort_order, is_active, last_product_seq, created_by "
                        + "FROM product_category WHERE category_code IN ('PRM','CLR','RMV','PMD','DRY','SCS','SUP','ETC') "
                        + "ORDER BY sort_order");

        assertThat(rows).extracting(r -> r.get("category_code"))
                .containsExactly("PRM", "CLR", "RMV", "PMD", "DRY", "SCS", "SUP", "ETC");
        assertThat(rows).extracting(r -> r.get("category_name"))
                .containsExactly("파마약", "염모제", "리무버·클리너", "파마기기", "드라이·아이롱", "가위·커트도구", "소모품(롯드·캡·호일)", "기타");
        assertThat(rows).extracting(r -> r.get("sort_order")).containsExactly(10, 20, 30, 40, 50, 60, 70, 99);
        assertThat(rows).allSatisfy(r -> {
            assertThat(r.get("is_active")).isEqualTo(true);
            assertThat(r.get("last_product_seq")).isEqualTo(0);
            assertThat(r.get("created_by")).isNull(); // 시스템 생성
        });
    }

    // ===== product_category =====

    @ParameterizedTest(name = "\"{0}\" → 거부")
    @ValueSource(strings = {"P", "prm", "P1", "PRMXYZ", "가나", "PR-M"})
    @DisplayName("카테고리 코드는 영문 대문자 2~5자만 허용한다 (1자, 소문자, 숫자, 6자, 한글, 하이픈 거부)")
    void categoryCodeFormatIsEnforced(String code) {
        // 6자는 CHECK 보다 먼저 컬럼 길이(VARCHAR(5))에 걸린다 — 어느 쪽이든 DB 가 거부하면 된다
        assertThat(failureState(() -> insertCategory(code, "이름" + UUID.randomUUID()))).isIn(CHECK_VIOLATION, STRING_TOO_LONG);
    }

    @Test
    @DisplayName("카테고리 코드·이름은 각각 유일하고, 이름은 공백만으로 둘 수 없다")
    void categoryCodeAndNameUnique() {
        String code = randomCode();
        String name = "중복" + UUID.randomUUID();
        insertCategory(code, name);

        assertThat(failureState(() -> insertCategory(code, "다른" + UUID.randomUUID()))).isEqualTo(UNIQUE_VIOLATION);
        assertThat(failureState(() -> insertCategory(randomCode(), name))).isEqualTo(UNIQUE_VIOLATION);
        assertThat(failureState(() -> insertCategory(randomCode(), "   "))).isEqualTo(CHECK_VIOLATION);
    }

    @Test
    @DisplayName("상품이 연결된 카테고리는 삭제할 수 없다 — 상품이 논리 삭제되어 있어도 (FK, CATEGORY_IN_USE 의 근거)")
    void categoryWithProductsCannotBeDeleted() {
        long categoryId = insertCategory(randomCode(), "연결" + UUID.randomUUID());
        long productId = insertProduct(categoryId, randomProductCode());
        appJdbc.update("UPDATE product SET is_deleted = TRUE, deleted_at = now() WHERE product_id = ?", productId);

        assertThat(failureState(() -> appJdbc.update("DELETE FROM product_category WHERE category_id = ?", categoryId))).isEqualTo(FOREIGN_KEY_VIOLATION);
    }

    @Test
    @DisplayName("상품이 없는 카테고리는 앱 계정으로 실제 삭제할 수 있다")
    void emptyCategoryCanBeDeleted() {
        long categoryId = insertCategory(randomCode(), "빈" + UUID.randomUUID());

        assertThat(appJdbc.update("DELETE FROM product_category WHERE category_id = ?", categoryId)).isEqualTo(1);
    }

    // ===== product =====

    @Test
    @DisplayName("product: 필수 값만 넣으면 단위 EA, 옵션 순번 0, 삭제 안 됨, 등록·수정 일시가 기본값으로 채워진다")
    void productDefaults() {
        long productId = insertProduct(insertCategory(randomCode(), "기본값" + UUID.randomUUID()), randomProductCode());

        Map<String, Object> row = appJdbc.queryForMap(
                "SELECT unit, last_sku_seq, is_deleted, deleted_at, created_at, updated_at FROM product WHERE product_id = ?",
                productId);

        assertThat(row.get("unit")).isEqualTo("EA");
        assertThat(row.get("last_sku_seq")).isEqualTo(0);
        assertThat(row.get("is_deleted")).isEqualTo(false);
        assertThat(row.get("deleted_at")).isNull();
        assertThat(row.get("created_at")).isNotNull();
        assertThat(row.get("updated_at")).isNotNull();
    }

    @ParameterizedTest(name = "\"{0}\" → 거부")
    @ValueSource(strings = {"AB", "clr-0001", "CLR_0001", "CLR 0001", "ABCDEFGHIJKLMNOPQ"})
    @DisplayName("상품코드는 영문 대문자·숫자·하이픈 3~16자만 허용한다 (2자, 소문자, 밑줄, 공백, 17자 거부)")
    void productCodeFormatIsEnforced(String code) {
        long categoryId = insertCategory(randomCode(), "코드" + UUID.randomUUID());

        assertThat(failureState(() -> insertProduct(categoryId, code))).isIn(CHECK_VIOLATION, STRING_TOO_LONG);
    }

    @Test
    @DisplayName("product: 없는 카테고리·허용 외 단위·삭제 일시 없는 삭제 표시는 거부된다")
    void productConstraints() {
        long categoryId = insertCategory(randomCode(), "제약" + UUID.randomUUID());

        assertThat(failureState(() -> insertProduct(-1L, randomProductCode()))).isEqualTo(FOREIGN_KEY_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO product (product_code, category_id, product_name, unit) VALUES (?, ?, '상품', 'KG')",
                randomProductCode(), categoryId))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO product (product_code, category_id, product_name, is_deleted) VALUES (?, ?, '상품', TRUE)",
                randomProductCode(), categoryId))).isEqualTo(CHECK_VIOLATION);
    }

    // ===== product_sku =====

    @Test
    @DisplayName("product_sku: 필수 값만 넣으면 매입가 0, 안전재고 0, 판매중, 순서 0, 삭제 안 됨 (기본 옵션 = 옵션명 NULL)")
    void skuDefaults() {
        long productId = newProduct();
        long skuId = insertSku(productId, randomProductCode(), null);

        Map<String, Object> row = appJdbc.queryForMap(
                "SELECT option_name, purchase_price, safety_stock, status, sort_order, is_deleted FROM product_sku WHERE sku_id = ?",
                skuId);

        assertThat(row.get("option_name")).isNull();
        assertThat(row.get("purchase_price")).asString().isEqualTo("0");
        assertThat(row.get("safety_stock")).isEqualTo(0);
        assertThat(row.get("status")).isEqualTo("ON_SALE");
        assertThat(row.get("sort_order")).isEqualTo(0);
        assertThat(row.get("is_deleted")).isEqualTo(false);
    }

    @ParameterizedTest(name = "\"{0}\" → 거부")
    @ValueSource(strings = {"", " 7N", "7N ", "   "})
    @DisplayName("옵션명은 빈 문자열·앞뒤 공백을 허용하지 않는다 (기본 옵션은 NULL 로만 표현)")
    void optionNameMustBeTrimmedAndNotEmpty(String optionName) {
        long productId = newProduct();

        assertThat(failureState(() -> insertSku(productId, randomProductCode(), optionName))).isEqualTo(CHECK_VIOLATION);
    }

    @Test
    @DisplayName("product_sku: 코드 형식·음수 가격·안전재고 범위·허용 외 상태·없는 상품은 거부된다")
    void skuConstraints() {
        long productId = newProduct();

        assertThat(failureState(() -> insertSku(productId, "clr-0001-01", "6N"))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertSku(productId, "ABCDEFGHIJKLMNOPQRSTU", "6N"))).isIn(CHECK_VIOLATION, STRING_TOO_LONG);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO product_sku (product_id, sku_code, sale_price) VALUES (?, ?, -1)", productId, randomProductCode()))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO product_sku (product_id, sku_code, sale_price, purchase_price) VALUES (?, ?, 0, -1)",
                productId, randomProductCode()))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO product_sku (product_id, sku_code, sale_price, safety_stock) VALUES (?, ?, 0, 100000)",
                productId, randomProductCode()))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> appJdbc.update(
                "INSERT INTO product_sku (product_id, sku_code, sale_price, status) VALUES (?, ?, 0, 'DELETED')",
                productId, randomProductCode()))).isEqualTo(CHECK_VIOLATION);
        assertThat(failureState(() -> insertSku(-1L, randomProductCode(), "6N"))).isEqualTo(FOREIGN_KEY_VIOLATION);
    }

    @Test
    @DisplayName("한 상품 안에서 옵션명은 대소문자 무시하고 유일하다 (7N / 7n 거부), 다른 상품은 같은 옵션명 허용")
    void optionNameUniqueWithinProductIgnoringCase() {
        long productId = newProduct();
        insertSku(productId, randomProductCode(), "7N");

        assertThat(failureState(() -> insertSku(productId, randomProductCode(), "7n"))).isEqualTo(UNIQUE_VIOLATION);
        assertThat(insertSku(newProduct(), randomProductCode(), "7N")).isPositive();
    }

    @Test
    @DisplayName("기본 옵션(옵션명 NULL)도 상품당 하나만 — NULL 끼리도 중복으로 본다")
    void onlyOneDefaultOptionPerProduct() {
        long productId = newProduct();
        insertSku(productId, randomProductCode(), null);

        assertThat(failureState(() -> insertSku(productId, randomProductCode(), null))).isEqualTo(UNIQUE_VIOLATION);
    }

    @Test
    @DisplayName("삭제한 옵션의 옵션명은 다시 쓸 수 있지만, 옵션 코드는 삭제 후에도 재사용할 수 없다")
    void deletedOptionFreesNameButNotCode() {
        long productId = newProduct();
        String code = randomProductCode();
        long skuId = insertSku(productId, code, "8N");
        appJdbc.update("UPDATE product_sku SET is_deleted = TRUE, deleted_at = now() WHERE sku_id = ?", skuId);

        assertThat(insertSku(productId, randomProductCode(), "8N")).isPositive();
        assertThat(failureState(() -> insertSku(newProduct(), code, "9N"))).isEqualTo(UNIQUE_VIOLATION);
    }

    // ===== 도우미 =====

    private long insertCategory(String code, String name) {
        return appJdbc.queryForObject(
                "INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, code, name);
    }

    private long insertProduct(long categoryId, String code) {
        return appJdbc.queryForObject(
                "INSERT INTO product (product_code, category_id, product_name) VALUES (?, ?, '테스트상품') RETURNING product_id",
                Long.class, code, categoryId);
    }

    private long insertSku(long productId, String code, String optionName) {
        return appJdbc.queryForObject(
                "INSERT INTO product_sku (product_id, sku_code, option_name, sale_price) VALUES (?, ?, ?, 9000) RETURNING sku_id",
                Long.class, productId, code, optionName);
    }

    /** 새 카테고리 아래 새 상품 */
    private long newProduct() {
        return insertProduct(insertCategory(randomCode(), "상품용" + UUID.randomUUID()), randomProductCode());
    }

    /** 영문 대문자 5자 무작위 카테고리 코드 (공유 DB 에서 다른 테스트와 겹치지 않게) */
    static String randomCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            sb.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        return sb.toString();
    }

    /** 무작위 상품·옵션 코드 (영문 대문자·숫자 12자) */
    private static String randomProductCode() {
        return "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
    }

    /**
     * SQL 을 세이브포인트 안에서 실행하고, 실패하면 PostgreSQL 오류 코드를, 성공하면 null 을 돌려준다.
     * 실패해도 세이브포인트까지만 롤백되어 테스트 트랜잭션은 계속 쓸 수 있다.
     */
    private String failureState(Runnable sql) {
        TransactionTemplate nested = new TransactionTemplate(transactionManager);
        nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        try {
            nested.executeWithoutResult(status -> sql.run());
            return null;
        } catch (DataAccessException e) {
            return sqlState(e);
        }
    }

    /** 예외 원인에서 PostgreSQL 오류 코드(SQLState)를 꺼낸다. */
    private static String sqlState(Throwable ex) {
        Throwable cause = ex;
        while (cause != null) {
            if (cause instanceof SQLException sqlException) {
                return sqlException.getSQLState();
            }
            cause = cause.getCause();
        }
        return null;
    }
}
