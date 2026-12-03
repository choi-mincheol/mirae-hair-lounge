package com.hairlounge.mirae.domain.inventory.mapper;

import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryRefType;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link InventoryTransactionMapper} 테스트 — 이력 등록 (생성 키, 모든 칼럼 저장). (T05-02) 각 테스트는 롤백된다.
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class InventoryTransactionMapperTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 1, 0, 0, 0, ZoneOffset.UTC);

    @Autowired
    private InventoryTransactionMapper mapper;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("입고 이력: 생성된 ID 가 채워지고 유형·수량·변동 후·출처·매입처·메모·발생 일시·처리자가 그대로 저장된다")
    void insertInbound() {
        long skuId = newSku();
        InventoryTransactionInsertParam param = new InventoryTransactionInsertParam(skuId, InventoryTxnType.INBOUND, 20, 25,
                InventoryRefType.MANUAL, null, null, "OO상사", "12월 정기 입고", T, 7L);

        assertThat(mapper.insert(param)).isEqualTo(1);

        assertThat(param.getTxnId()).isNotNull();
        Map<String, Object> row = jdbc.queryForMap("SELECT sku_id, txn_type, quantity, quantity_after, ref_type, ref_id, reason_code, "
                + "supplier_name, memo, created_at = ? AS at_ok, created_by FROM inventory_transaction WHERE txn_id = ?", T, param.getTxnId());
        assertThat(row).containsEntry("sku_id", skuId).containsEntry("txn_type", "INBOUND").containsEntry("quantity", 20)
                .containsEntry("quantity_after", 25).containsEntry("ref_type", "MANUAL").containsEntry("supplier_name", "OO상사")
                .containsEntry("memo", "12월 정기 입고").containsEntry("at_ok", true).containsEntry("created_by", 7L);
        assertThat(row.get("ref_id")).isNull();
        assertThat(row.get("reason_code")).isNull();
    }

    @Test
    @DisplayName("조정 이력: 사유 코드가 저장된다")
    void insertAdjustment() {
        long skuId = newSku();
        InventoryTransactionInsertParam param = new InventoryTransactionInsertParam(skuId, InventoryTxnType.ADJUST_OUT, 1, 0,
                InventoryRefType.MANUAL, null, InventoryReasonCode.DAMAGED, null, null, T, 7L);

        mapper.insert(param);

        assertThat(jdbc.queryForObject("SELECT reason_code FROM inventory_transaction WHERE txn_id = ?", String.class, param.getTxnId()))
                .isEqualTo("DAMAGED");
    }

    /** 새 카테고리·상품 아래 옵션 하나 */
    private long newSku() {
        StringBuilder category = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            category.append((char) ('A' + ThreadLocalRandom.current().nextInt(26)));
        }
        long categoryId = jdbc.queryForObject("INSERT INTO product_category (category_code, category_name) VALUES (?, ?) RETURNING category_id",
                Long.class, category.toString(), "이력매퍼" + UUID.randomUUID());
        String code = "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase();
        long productId = jdbc.queryForObject("INSERT INTO product (product_code, category_id, product_name) VALUES (?, ?, '이력상품') "
                + "RETURNING product_id", Long.class, code, categoryId);
        return jdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, sale_price) VALUES (?, ?, 9000) RETURNING sku_id",
                Long.class, productId, code);
    }
}
