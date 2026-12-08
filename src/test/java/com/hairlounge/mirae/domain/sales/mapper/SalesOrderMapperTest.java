package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuMapper;
import com.hairlounge.mirae.domain.product.mapper.SkuSaleInfo;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 판매 등록 SQL 테스트 (T06-01) — 판매·품목 등록, 판매 등록용 옵션 정보 조회({@code ProductSkuMapper#findSaleInfoByIds}).
 *
 * <p>공유 DB 라 거래처·상품 코드와 판매번호는 무작위 (S-033). 각 테스트는 끝나면 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class SalesOrderMapperTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 8, 1, 0, 0, 0, ZoneOffset.UTC);

    @Autowired
    private SalesOrderMapper orderMapper;
    @Autowired
    private ProductSkuMapper skuMapper;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("판매 등록: 생성된 ID 가 채워지고 상태 DRAFT·금액·메모·등록자/수정자·일시가 저장된다")
    void insertOrder() {
        long customerId = newCustomer();
        String orderNo = randomOrderNo();
        SalesOrderInsertParam param = new SalesOrderInsertParam(orderNo, customerId, LocalDate.of(2026, 12, 8),
                new BigDecimal("11000"), new BigDecimal("10000"), new BigDecimal("1000"), "오후 납품", NOW, 7L);

        assertThat(orderMapper.insert(param)).isEqualTo(1);

        assertThat(param.getOrderId()).isNotNull();
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM sales_order WHERE order_id = ?", param.getOrderId());
        assertThat(row.get("order_no")).isEqualTo(orderNo);
        assertThat(row.get("customer_id")).isEqualTo(customerId);
        assertThat(row.get("order_date").toString()).isEqualTo("2026-12-08");
        assertThat(row.get("status")).isEqualTo("DRAFT");
        assertThat(row.get("total_amount").toString()).isEqualTo("11000");
        assertThat(row.get("supply_amount").toString()).isEqualTo("10000");
        assertThat(row.get("vat_amount").toString()).isEqualTo("1000");
        assertThat(row.get("memo")).isEqualTo("오후 납품");
        assertThat(row.get("created_by")).isEqualTo(7L);
        assertThat(row.get("updated_by")).isEqualTo(7L);
        assertThat(row.get("confirmed_at")).isNull();
    }

    @Test
    @DisplayName("품목 일괄 등록: 줄마다 행 번호·옵션·스냅샷(코드·상품명·옵션명·규격·단위)·수량·기준가·단가·금액이 저장된다")
    void insertItems() {
        long orderId = newOrder();
        long skuA = newSku("6N", 9000, false, false, SkuStatus.ON_SALE);
        long skuB = newSku(null, 89000, false, false, SkuStatus.ON_SALE);
        List<SalesOrderItemValues> items = List.of(
                new SalesOrderItemValues(1, skuA, "SNAP-A", "염모제", "6N", "100ml", "BOTTLE", 10,
                        new BigDecimal("9000"), new BigDecimal("9000"), new BigDecimal("90000")),
                new SalesOrderItemValues(2, skuB, "SNAP-B", "가위", null, null, "EA", 3,
                        new BigDecimal("89000"), new BigDecimal("85000"), new BigDecimal("255000")));

        assertThat(orderMapper.insertItems(orderId, items)).isEqualTo(2);

        assertThat(jdbc.queryForList("SELECT line_no, sku_id, sku_code_snapshot, product_name_snapshot, option_name_snapshot, spec_snapshot, "
                + "unit_snapshot, quantity, base_price, unit_price, amount FROM sales_order_item WHERE order_id = ? ORDER BY line_no", orderId))
                .extracting(r -> r.get("line_no"), r -> r.get("sku_id"), r -> r.get("sku_code_snapshot"), r -> r.get("product_name_snapshot"),
                        r -> r.get("option_name_snapshot"), r -> r.get("spec_snapshot"), r -> r.get("unit_snapshot"), r -> r.get("quantity"),
                        r -> r.get("base_price").toString(), r -> r.get("unit_price").toString(), r -> r.get("amount").toString())
                .containsExactly(
                        tuple(1, skuA, "SNAP-A", "염모제", "6N", "100ml", "BOTTLE", 10, "9000", "9000", "90000"),
                        tuple(2, skuB, "SNAP-B", "가위", null, null, "EA", 3, "89000", "85000", "255000"));
    }

    @Test
    @DisplayName("판매 등록용 옵션 정보: 상품명·규격·단위·옵션 코드/이름·판매가·상태를 읽고, 판매중지는 포함, 삭제된 옵션·삭제된 상품의 옵션·없는 옵션은 빠진다")
    void findSaleInfoByIds() {
        long onSale = newSku("6N", 9000, false, false, SkuStatus.ON_SALE);
        long stopped = newSku("7N", 9500, false, false, SkuStatus.STOPPED);
        long deletedSku = newSku("8N", 9000, true, false, SkuStatus.ON_SALE);
        long deletedProduct = newSku("9N", 9000, false, true, SkuStatus.ON_SALE);

        List<SkuSaleInfo> found = skuMapper.findSaleInfoByIds(List.of(onSale, stopped, deletedSku, deletedProduct, Long.MAX_VALUE));

        assertThat(found)
                .extracting(SkuSaleInfo::skuId, SkuSaleInfo::optionName, SkuSaleInfo::productName, SkuSaleInfo::spec,
                        SkuSaleInfo::unit, SkuSaleInfo::salePrice, SkuSaleInfo::status)
                .containsExactlyInAnyOrder(
                        tuple(onSale, "6N", "판매상품", "100ml", ProductUnit.BOTTLE, new BigDecimal("9000"), SkuStatus.ON_SALE),
                        tuple(stopped, "7N", "판매상품", "100ml", ProductUnit.BOTTLE, new BigDecimal("9500"), SkuStatus.STOPPED));
        assertThat(found).allSatisfy(info -> assertThat(info.skuCode()).isNotBlank());
    }

    // ===== 도우미 =====

    private long newOrder() {
        return jdbc.queryForObject("INSERT INTO sales_order (order_no, customer_id, order_date) VALUES (?, ?, '2026-12-08') RETURNING order_id",
                Long.class, randomOrderNo(), newCustomer());
    }

    private long newCustomer() {
        return jdbc.queryForObject("INSERT INTO customer (customer_code, salon_name) VALUES (?, '판매매퍼 미용실') RETURNING customer_id",
                Long.class, "C-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)));
    }

    /** 옵션 하나 (상품 하나에 옵션 하나). 삭제·판매중지 상태를 정할 수 있다 */
    private long newSku(String optionName, int salePrice, boolean skuDeleted, boolean productDeleted, SkuStatus status) {
        long categoryId = jdbc.queryForObject("INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, randomCategoryCode(), "판매매퍼" + UUID.randomUUID());
        String code = "M" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
        long productId = jdbc.queryForObject("INSERT INTO product (product_code, category_id, product_name, spec, unit, is_deleted, deleted_at) "
                        + "VALUES (?, ?, '판매상품', '100ml', 'BOTTLE', ?, CASE WHEN ? THEN now() END) RETURNING product_id",
                Long.class, code, categoryId, productDeleted, productDeleted);
        return jdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, option_name, sale_price, status, is_deleted, deleted_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, CASE WHEN ? THEN now() END) RETURNING sku_id",
                Long.class, productId, code + "-01", optionName, salePrice, status.name(), skuDeleted, skuDeleted);
    }

    private static String randomOrderNo() {
        return "SO-21991230-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999));
    }

    private static String randomCategoryCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            sb.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        return sb.toString();
    }
}
