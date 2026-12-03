package com.hairlounge.mirae.domain.inventory.mapper;

import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryRefType;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.dto.InventoryHistoryResponse;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link InventoryTransactionMapper} 테스트 — 이력 등록 (생성 키, 모든 칼럼 저장) (T05-02),
 * 이력 조회 (최신순·삭제 옵션 포함·처리자 이름·검색어·옵션·유형·기간 경계·한 건) (T05-03). 각 테스트는 롤백된다.
 * 공유 DB 라 조회는 테스트마다 만든 옵션·고유 상품 코드로 좁힌다 (S-033).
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

    @Test
    @DisplayName("조회: 최신순(같은 시각이면 큰 ID 먼저), 상품·옵션·처리자 이름·사유·매입처 매핑, 처리자 없으면 이름 null, 개수")
    void searchOrderAndMapping() {
        long skuId = newSku();
        long userId = jdbc.queryForObject("INSERT INTO app_user (login_id, password_hash, user_name, role) VALUES (?, 'x', '김미래', 'USER') "
                + "RETURNING user_id", Long.class, "h" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        long first = insert(skuId, InventoryTxnType.INBOUND, 10, 10, null, "OO상사", T, userId);
        long sameTimeA = insert(skuId, InventoryTxnType.ADJUST_OUT, 2, 8, InventoryReasonCode.DAMAGED, null, T.plusHours(1), userId);
        long sameTimeB = insert(skuId, InventoryTxnType.ADJUST_IN, 1, 9, InventoryReasonCode.STOCKTAKE, null, T.plusHours(1), null);

        InventoryTransactionSearchCondition cond = new InventoryTransactionSearchCondition(null, skuId, null, null, null);
        List<InventoryHistoryResponse> rows = mapper.search(cond, 10, 0);

        assertThat(rows).extracting(InventoryHistoryResponse::txnId).containsExactly(sameTimeB, sameTimeA, first);
        assertThat(mapper.count(cond)).isEqualTo(3);
        InventoryHistoryResponse inbound = rows.get(2);
        assertThat(inbound.skuId()).isEqualTo(skuId);
        assertThat(inbound.productName()).isEqualTo("이력상품");
        assertThat(inbound.optionName()).isEqualTo("기본");
        assertThat(inbound.skuCode()).isEqualTo(inbound.productCode());
        assertThat(inbound.skuDeleted()).isFalse();
        assertThat(inbound.txnType()).isEqualTo(InventoryTxnType.INBOUND);
        assertThat(inbound.quantity()).isEqualTo(10);
        assertThat(inbound.signedQuantity()).isEqualTo(10);
        assertThat(inbound.quantityAfter()).isEqualTo(10);
        assertThat(inbound.refType()).isEqualTo(InventoryRefType.MANUAL);
        assertThat(inbound.supplierName()).isEqualTo("OO상사");
        assertThat(inbound.createdAt()).isEqualTo(T);
        assertThat(inbound.createdBy()).isEqualTo(userId);
        assertThat(inbound.createdByName()).isEqualTo("김미래");
        assertThat(rows.get(1).reasonCode()).isEqualTo(InventoryReasonCode.DAMAGED);
        assertThat(rows.get(1).signedQuantity()).isEqualTo(-2);
        assertThat(rows.get(0).createdBy()).isNull();
        assertThat(rows.get(0).createdByName()).isNull();
        assertThat(mapper.search(cond, 2, 2)).extracting(InventoryHistoryResponse::txnId).containsExactly(first);
    }

    @Test
    @DisplayName("조회 조건: 검색어(상품코드·옵션명, % 이스케이프) / 유형 / 기간 [from, to) 경계 / 삭제된 옵션·상품 이력도 나온다(skuDeleted)")
    void searchFilters() {
        long skuId = newSku();
        String code = jdbc.queryForObject("SELECT sku_code FROM product_sku WHERE sku_id = ?", String.class, skuId);
        long atFrom = insert(skuId, InventoryTxnType.INBOUND, 5, 5, null, null, T, 1L);
        long beforeTo = insert(skuId, InventoryTxnType.ADJUST_OUT, 1, 4, InventoryReasonCode.LOST, null, T.plusDays(1).minusNanos(1000), 1L);
        long atTo = insert(skuId, InventoryTxnType.INBOUND, 1, 5, null, null, T.plusDays(1), 1L);

        assertThat(ids(new InventoryTransactionSearchCondition(code.toLowerCase(), null, null, null, null))).containsExactly(atTo, beforeTo, atFrom);
        assertThat(ids(new InventoryTransactionSearchCondition("기본", skuId, null, null, null))).hasSize(3);
        assertThat(ids(new InventoryTransactionSearchCondition("\\%", skuId, null, null, null))).as("% 는 글자 그대로").isEmpty();
        assertThat(ids(new InventoryTransactionSearchCondition(null, skuId, InventoryTxnType.ADJUST_OUT, null, null))).containsExactly(beforeTo);
        assertThat(ids(new InventoryTransactionSearchCondition(null, skuId, null, T, T.plusDays(1))))
                .as("시작 시각은 포함, 끝 시각은 미포함").containsExactly(beforeTo, atFrom);
        assertThat(ids(new InventoryTransactionSearchCondition(null, skuId, null, T.plusNanos(1000), null))).containsExactly(atTo, beforeTo);

        jdbc.update("UPDATE product_sku SET is_deleted = TRUE, deleted_at = now() WHERE sku_id = ?", skuId);
        List<InventoryHistoryResponse> afterDelete = mapper.search(new InventoryTransactionSearchCondition(null, skuId, null, null, null), 10, 0);
        assertThat(afterDelete).hasSize(3).allMatch(InventoryHistoryResponse::skuDeleted);
    }

    @Test
    @DisplayName("한 건 조회: 있으면 같은 매핑, 없으면 빈 값")
    void findById() {
        long skuId = newSku();
        long txnId = insert(skuId, InventoryTxnType.INBOUND, 3, 3, null, null, T, 1L);

        assertThat(mapper.findById(txnId)).get().extracting(InventoryHistoryResponse::skuId, InventoryHistoryResponse::quantityAfter)
                .containsExactly(skuId, 3);
        assertThat(mapper.findById(Long.MAX_VALUE)).isEmpty();
    }

    private long insert(long skuId, InventoryTxnType type, int quantity, int after, InventoryReasonCode reason, String supplier,
                        OffsetDateTime at, Long by) {
        if (by == null) {
            // 처리자 없는 이력 — 등록 파라미터는 처리자를 늘 받으므로 SQL 로 직접 넣는다 (이력은 UPDATE 권한이 없어 나중에 비울 수 없다)
            return jdbc.queryForObject("INSERT INTO inventory_transaction (sku_id, txn_type, quantity, quantity_after, ref_type, reason_code, "
                            + "supplier_name, created_at) VALUES (?, ?, ?, ?, 'MANUAL', ?, ?, ?) RETURNING txn_id", Long.class,
                    skuId, type.name(), quantity, after, reason == null ? null : reason.name(), supplier, at);
        }
        InventoryTransactionInsertParam param = new InventoryTransactionInsertParam(skuId, type, quantity, after,
                InventoryRefType.MANUAL, null, reason, supplier, null, at, by);
        mapper.insert(param);
        return param.getTxnId();
    }

    private List<Long> ids(InventoryTransactionSearchCondition cond) {
        return mapper.search(cond, 100, 0).stream().map(InventoryHistoryResponse::txnId).toList();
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
        return jdbc.queryForObject("INSERT INTO product_sku (product_id, sku_code, option_name, sale_price) VALUES (?, ?, '기본', 9000) "
                + "RETURNING sku_id", Long.class, productId, code);
    }
}
