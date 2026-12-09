package com.hairlounge.mirae.domain.receivable.mapper;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;
import com.hairlounge.mirae.domain.receivable.domain.ReceiptSortColumn;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptResponse;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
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

/**
 * 수금 SQL 테스트 (T09-01) — 등록·한 건·내역 검색(검색어·거래처·방법·기간·정렬·삭제 제외)·합계·논리 삭제·거래처별 존재.
 *
 * <p>공유 DB 라 테스트마다 <b>고유 상호</b>의 거래처를 만들고 그 상호로만 검색한다 (S-033). 각 테스트는 끝나면 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class ReceiptMapperTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 9, 1, 0, 0, 0, ZoneOffset.UTC);
    private static final Sort<ReceiptSortColumn> DATE_DESC = new Sort<>(ReceiptSortColumn.RECEIPT_DATE, SortDirection.DESC);

    @Autowired
    private ReceiptMapper receiptMapper;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("등록: 생성된 ID 가 채워지고 거래처·수금일·금액·방법·메모·등록자/수정자·일시가 저장된다 / 한 건 조회는 거래처 코드·상호·등록자 이름 포함")
    void insertAndFind() {
        String name = uniqueName();
        long customerId = newCustomer(name);
        long userId = newUser("수금담당");
        ReceiptInsertParam param = new ReceiptInsertParam(customerId, LocalDate.of(2026, 12, 9), new BigDecimal("50000"),
                ReceiptMethod.TRANSFER, "11월분", NOW, userId);

        assertThat(receiptMapper.insert(param)).isEqualTo(1);

        assertThat(param.getReceiptId()).isNotNull();
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM receipt WHERE receipt_id = ?", param.getReceiptId());
        assertThat(row.get("customer_id")).isEqualTo(customerId);
        assertThat(row.get("receipt_date").toString()).isEqualTo("2026-12-09");
        assertThat(row.get("amount").toString()).isEqualTo("50000");
        assertThat(row.get("method")).isEqualTo("TRANSFER");
        assertThat(row.get("memo")).isEqualTo("11월분");
        assertThat(row.get("created_by")).isEqualTo(userId);
        assertThat(row.get("updated_by")).isEqualTo(userId);
        assertThat(row.get("is_deleted")).isEqualTo(false);

        ReceiptResponse found = receiptMapper.findById(param.getReceiptId()).orElseThrow();
        assertThat(found.customerId()).isEqualTo(customerId);
        assertThat(found.salonName()).isEqualTo(name);
        assertThat(found.customerCode()).startsWith("C-");
        assertThat(found.amount()).isEqualByComparingTo("50000");
        assertThat(found.method()).isEqualTo(ReceiptMethod.TRANSFER);
        assertThat(found.memo()).isEqualTo("11월분");
        assertThat(found.createdByName()).isEqualTo("수금담당");
        assertThat(found.createdAt()).isNotNull();
    }

    @Test
    @DisplayName("내역 검색: 검색어(상호) + 거래처·방법·기간(양 끝 포함) 조건, 삭제된 수금은 빠진다 / 합계는 페이지와 무관하게 조건 전체")
    void searchFilters() {
        String name = uniqueName();
        long a = newCustomer(name + " 가");
        long b = newCustomer(name + " 나");
        insert(a, "2026-11-30", 10000, "CASH");
        insert(a, "2026-12-01", 20000, "TRANSFER");
        insert(b, "2026-12-09", 30000, "CASH");
        long deleted = insert(b, "2026-12-05", 99000, "CASH");
        receiptMapper.softDelete(deleted, NOW, 1L);
        String kw = LikePattern.escape(name);

        assertThat(amounts(new ReceiptSearchCondition(kw, null, null, null, null))).containsExactly(30000, 20000, 10000);
        assertThat(receiptMapper.count(new ReceiptSearchCondition(kw, null, null, null, null))).isEqualTo(3);
        assertThat(receiptMapper.sumAmount(new ReceiptSearchCondition(kw, null, null, null, null))).isEqualByComparingTo("60000");

        assertThat(amounts(new ReceiptSearchCondition(kw, a, null, null, null))).containsExactly(20000, 10000);
        assertThat(amounts(new ReceiptSearchCondition(kw, null, ReceiptMethod.CASH, null, null))).containsExactly(30000, 10000);
        assertThat(amounts(new ReceiptSearchCondition(kw, null, null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 9))))
                .containsExactly(30000, 20000);
        assertThat(receiptMapper.sumAmount(new ReceiptSearchCondition(kw, null, ReceiptMethod.CARD, null, null))).isEqualByComparingTo("0");

        // 페이지가 1건이어도 합계는 조건 전체
        assertThat(receiptMapper.search(new ReceiptSearchCondition(kw, null, null, null, null), DATE_DESC, 1, 0)).hasSize(1);
    }

    @Test
    @DisplayName("정렬: 금액 큰 순·수금일 오래된 순, 같은 날이면 최근 등록 먼저 / 검색어의 % 는 글자 그대로 (LIKE 이스케이프)")
    void sortAndEscape() {
        String name = uniqueName();
        long c = newCustomer(name);
        long first = insert(c, "2026-12-01", 5000, "CASH");
        long second = insert(c, "2026-12-01", 7000, "CASH");
        insert(c, "2026-11-01", 9000, "CASH");
        String kw = LikePattern.escape(name);

        assertThat(receiptMapper.search(new ReceiptSearchCondition(kw, null, null, null, null),
                new Sort<>(ReceiptSortColumn.AMOUNT, SortDirection.DESC), 10, 0))
                .extracting(r -> r.amount().intValue()).containsExactly(9000, 7000, 5000);
        assertThat(receiptMapper.search(new ReceiptSearchCondition(kw, null, null, null, null),
                new Sort<>(ReceiptSortColumn.RECEIPT_DATE, SortDirection.ASC), 10, 0))
                .extracting(ReceiptResponse::receiptId).last().isEqualTo(first);
        assertThat(receiptMapper.search(new ReceiptSearchCondition(kw, null, null, null, null), DATE_DESC, 10, 0))
                .extracting(ReceiptResponse::receiptId).startsWith(second, first);

        assertThat(receiptMapper.count(new ReceiptSearchCondition(LikePattern.escape(name + "%"), null, null, null, null))).isZero();
    }

    @Test
    @DisplayName("논리 삭제: 삭제 표시·일시·삭제자, 한 건 조회에서 빠진다 / 두 번째 삭제는 0행 / 거래처별 존재는 삭제되지 않은 수금만 본다")
    void softDeleteAndExists() {
        // 같은 SqlSession 안에서 같은 조회를 다시 부르면 1차 캐시 값이 나오므로(S-043), "없음" 은 다른 거래처로 확인한다
        assertThat(receiptMapper.existsByCustomer(newCustomer(uniqueName()))).isFalse();
        long c = newCustomer(uniqueName());
        long id = insert(c, "2026-12-09", 1000, "ETC");
        assertThat(receiptMapper.existsByCustomer(c)).isTrue();

        assertThat(receiptMapper.softDelete(id, NOW, 7L)).isEqualTo(1);
        Map<String, Object> row = jdbc.queryForMap("SELECT is_deleted, deleted_at, deleted_by, updated_by FROM receipt WHERE receipt_id = ?", id);
        assertThat(row.get("is_deleted")).isEqualTo(true);
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("deleted_by")).isEqualTo(7L);
        assertThat(row.get("updated_by")).isEqualTo(7L);

        assertThat(receiptMapper.findById(id)).isEmpty();
        assertThat(receiptMapper.softDelete(id, NOW, 7L)).isZero();
        assertThat(receiptMapper.existsByCustomer(c)).isFalse();
    }

    // ===== 도우미 =====

    private List<Integer> amounts(ReceiptSearchCondition condition) {
        return receiptMapper.search(condition, DATE_DESC, 100, 0).stream().map(r -> r.amount().intValue()).toList();
    }

    private long insert(long customerId, String date, int amount, String method) {
        return jdbc.queryForObject("INSERT INTO receipt (customer_id, receipt_date, amount, method) VALUES (?, ?::date, ?, ?) RETURNING receipt_id",
                Long.class, customerId, date, amount, method);
    }

    private long newCustomer(String salonName) {
        return jdbc.queryForObject("INSERT INTO customer (customer_code, salon_name) VALUES (?, ?) RETURNING customer_id",
                Long.class, "C-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)), salonName);
    }

    private long newUser(String name) {
        return jdbc.queryForObject("INSERT INTO app_user (login_id, password_hash, user_name, role) VALUES (?, 'x', ?, 'USER') RETURNING user_id",
                Long.class, "rc" + UUID.randomUUID().toString().replace("-", "").substring(0, 10), name);
    }

    /** 다른 테스트와 겹치지 않는 상호 */
    private static String uniqueName() {
        return "수금매퍼" + UUID.randomUUID().toString().substring(0, 8);
    }
}
