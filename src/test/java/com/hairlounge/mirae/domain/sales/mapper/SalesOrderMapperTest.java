package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuMapper;
import com.hairlounge.mirae.domain.product.mapper.SkuSaleInfo;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderSortColumn;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemResponse;
import com.hairlounge.mirae.domain.sales.dto.LastSalePriceResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderSummaryResponse;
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
import static org.assertj.core.api.Assertions.tuple;

/**
 * 판매 SQL 테스트 — T06-01 판매·품목 등록, 판매 등록용 옵션 정보 조회({@code ProductSkuMapper#findSaleInfoByIds}),
 * T06-02 목록 검색·정렬·합계, 상세·품목, 거래처별 존재, 잠금, 머리 수정, 품목 교체, 임시 저장 삭제, T06-03 확정·취소 저장,
 * T09-07 거래처 × 옵션별 지난번 판매 단가.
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

    // ===== 조회 (T06-02) =====

    @Test
    @DisplayName("목록: 거래처 조건, 기본 정렬 판매일 최신순(같은 날은 최근 등록 먼저), 품목 수·등록자 이름, 개수·페이지")
    void searchByCustomerDefaultSort() {
        long customer = newCustomer();
        long other = newCustomer();
        long userId = newUser("김판매");
        long first = insertOrder(customer, "2026-12-01", SalesOrderStatus.DRAFT, 11000, userId);
        long second = insertOrder(customer, "2026-12-05", SalesOrderStatus.CONFIRMED, 22000, userId);
        long third = insertOrder(customer, "2026-12-05", SalesOrderStatus.CANCELED, 33000, null);
        insertOrder(other, "2026-12-05", SalesOrderStatus.DRAFT, 44000, userId);
        insertItem(first, 1, newSku("6N", 9000, false, false, SkuStatus.ON_SALE));
        insertItem(first, 2, newSku("7N", 9000, false, false, SkuStatus.ON_SALE));

        SalesOrderSearchCondition cond = condition(null, customer, null, null, null);
        List<SalesOrderSummaryResponse> rows = orderMapper.search(cond, sort(SalesOrderSortColumn.ORDER_DATE, SortDirection.DESC), 10, 0);

        assertThat(orderMapper.count(cond)).isEqualTo(3);
        assertThat(rows).extracting(SalesOrderSummaryResponse::orderId).containsExactly(third, second, first);
        SalesOrderSummaryResponse firstRow = rows.get(2);
        assertThat(firstRow.status()).isEqualTo(SalesOrderStatus.DRAFT);
        assertThat(firstRow.orderDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(firstRow.customerId()).isEqualTo(customer);
        assertThat(firstRow.salonName()).isEqualTo("판매매퍼 미용실");
        assertThat(firstRow.customerCode()).startsWith("C-");
        assertThat(firstRow.totalAmount()).isEqualByComparingTo("11000");
        assertThat(firstRow.itemCount()).isEqualTo(2);
        assertThat(firstRow.createdByName()).isEqualTo("김판매");
        assertThat(firstRow.createdAt()).isNotNull();
        assertThat(rows.get(0).itemCount()).isZero();
        assertThat(rows.get(0).createdByName()).isNull();
        // 페이지: 두 번째 줄부터 1건
        assertThat(orderMapper.search(cond, sort(SalesOrderSortColumn.ORDER_DATE, SortDirection.DESC), 1, 1))
                .extracting(SalesOrderSummaryResponse::orderId).containsExactly(second);
    }

    @Test
    @DisplayName("목록: 상태·판매일 기간(양 끝 포함) 조건, 합계·판매일·판매번호 정렬")
    void searchFiltersAndSorts() {
        long customer = newCustomer();
        long a = insertOrder(customer, "2026-11-30", SalesOrderStatus.CONFIRMED, 33000, null);
        long b = insertOrder(customer, "2026-12-01", SalesOrderStatus.CONFIRMED, 11000, null);
        long c = insertOrder(customer, "2026-12-31", SalesOrderStatus.DRAFT, 22000, null);
        long d = insertOrder(customer, "2027-01-01", SalesOrderStatus.CONFIRMED, 44000, null);

        assertThat(ids(condition(null, customer, null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)),
                SalesOrderSortColumn.TOTAL_AMOUNT, SortDirection.ASC)).containsExactly(b, c);
        assertThat(ids(condition(null, customer, SalesOrderStatus.CONFIRMED, null, null),
                SalesOrderSortColumn.TOTAL_AMOUNT, SortDirection.DESC)).containsExactly(d, a, b);
        assertThat(ids(condition(null, customer, null, LocalDate.of(2027, 1, 1), null),
                SalesOrderSortColumn.ORDER_DATE, SortDirection.ASC)).containsExactly(d);
        assertThat(ids(condition(null, customer, null, null, LocalDate.of(2026, 11, 30)),
                SalesOrderSortColumn.ORDER_DATE, SortDirection.ASC)).containsExactly(a);
        assertThat(ids(condition(null, customer, null, null, null),
                SalesOrderSortColumn.ORDER_DATE, SortDirection.ASC)).containsExactly(a, b, c, d);
        // 판매번호 정렬은 번호(문자열) 순 — 등록 순서와 무관
        List<String> numbers = jdbc.queryForList("SELECT order_no FROM sales_order WHERE customer_id = ? ORDER BY order_no DESC",
                String.class, customer);
        assertThat(orderMapper.search(condition(null, customer, null, null, null), sort(SalesOrderSortColumn.ORDER_NO, SortDirection.DESC), 10, 0))
                .extracting(SalesOrderSummaryResponse::orderNo).containsExactlyElementsOf(numbers);
    }

    @Test
    @DisplayName("목록 검색어: 판매번호·상호·거래처 코드 부분 일치(대소문자 무시), LIKE 특수문자 % 는 글자 그대로")
    void searchByKeyword() {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        long customer = jdbc.queryForObject("INSERT INTO customer (customer_code, salon_name) VALUES (?, ?) RETURNING customer_id",
                Long.class, "C-" + (10000000 + ThreadLocalRandom.current().nextInt(89999999)), "hair" + tag + " 100%살롱");
        long order = insertOrder(customer, "2026-12-01", SalesOrderStatus.DRAFT, 11000, null);
        String orderNo = jdbc.queryForObject("SELECT order_no FROM sales_order WHERE order_id = ?", String.class, order);
        String customerCode = jdbc.queryForObject("SELECT customer_code FROM customer WHERE customer_id = ?", String.class, customer);

        assertThat(keywordIds(("HAIR" + tag).toUpperCase())).containsExactly(order);
        assertThat(keywordIds(orderNo.substring(3).toLowerCase())).containsExactly(order);
        assertThat(keywordIds(customerCode)).containsExactly(order);
        assertThat(keywordIds(tag + " 100%")).containsExactly(order);
        // '%' 가 와일드카드라면 "1%살롱" 이 "100%살롱" 에 걸린다 — 글자 그대로 비교라 걸리지 않아야 한다
        assertThat(orderMapper.count(condition(tag + " 1%살롱", null, null, null, null))).isZero();
    }

    @Test
    @DisplayName("합계: 조건 전체(페이지 무관)의 확정 합계·임시 저장 합계 — 취소는 빼고, 없으면 0")
    void totals() {
        long customer = newCustomer();
        insertOrder(customer, "2026-12-01", SalesOrderStatus.CONFIRMED, 11000, null);
        insertOrder(customer, "2026-12-02", SalesOrderStatus.CONFIRMED, 22000, null);
        insertOrder(customer, "2026-12-03", SalesOrderStatus.DRAFT, 55000, null);
        insertOrder(customer, "2026-12-04", SalesOrderStatus.CANCELED, 44000, null);

        SalesOrderTotals all = orderMapper.totals(condition(null, customer, null, null, null));
        assertThat(all.confirmedTotal()).isEqualByComparingTo("33000");
        assertThat(all.draftTotal()).isEqualByComparingTo("55000");
        SalesOrderTotals period = orderMapper.totals(condition(null, customer, null, LocalDate.of(2026, 12, 2), null));
        assertThat(period.confirmedTotal()).isEqualByComparingTo("22000");
        SalesOrderTotals none = orderMapper.totals(condition(null, newCustomer(), null, null, null));
        assertThat(none.confirmedTotal()).isEqualByComparingTo("0");
        assertThat(none.draftTotal()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("상세: 머리 정보·거래처·처리자 이름(등록·확정·취소)·취소 사유, 품목은 행 번호 순 스냅샷 / 없으면 빈 Optional")
    void findDetailAndItems() {
        long customer = newCustomer();
        long creator = newUser("김등록");
        long confirmer = newUser("이확정");
        long canceler = newUser("박취소");
        long orderId = insertOrder(customer, "2026-12-05", SalesOrderStatus.CANCELED, 11000, creator);
        jdbc.update("UPDATE sales_order SET confirmed_by = ?, canceled_by = ?, memo = '메모' WHERE order_id = ?", confirmer, canceler, orderId);
        long skuA = newSku("6N", 9000, false, false, SkuStatus.ON_SALE);
        long skuB = newSku("7N", 9000, false, false, SkuStatus.ON_SALE);
        insertItem(orderId, 2, skuB);
        insertItem(orderId, 1, skuA);

        SalesOrderDetailRow row = orderMapper.findDetail(orderId).orElseThrow();
        assertThat(row.orderNo()).startsWith("SO-");
        assertThat(row.status()).isEqualTo(SalesOrderStatus.CANCELED);
        assertThat(row.customerId()).isEqualTo(customer);
        assertThat(row.salonName()).isEqualTo("판매매퍼 미용실");
        assertThat(row.orderDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(row.totalAmount()).isEqualByComparingTo("11000");
        assertThat(row.supplyAmount()).isEqualByComparingTo("10000");
        assertThat(row.vatAmount()).isEqualByComparingTo("1000");
        assertThat(row.memo()).isEqualTo("메모");
        assertThat(row.createdByName()).isEqualTo("김등록");
        assertThat(row.confirmedByName()).isEqualTo("이확정");
        assertThat(row.canceledByName()).isEqualTo("박취소");
        assertThat(row.createdAt()).isNotNull();
        assertThat(row.updatedAt()).isNotNull();
        assertThat(row.confirmedAt()).isNotNull();
        assertThat(row.canceledAt()).isNotNull();
        assertThat(row.cancelReason()).isEqualTo("테스트 취소");

        assertThat(orderMapper.findItems(orderId))
                .extracting(SalesOrderItemResponse::lineNo, SalesOrderItemResponse::skuId, SalesOrderItemResponse::skuCode,
                        SalesOrderItemResponse::productName, SalesOrderItemResponse::unit, SalesOrderItemResponse::quantity,
                        i -> i.basePrice().toPlainString(), i -> i.unitPrice().toPlainString(), i -> i.amount().toPlainString())
                .containsExactly(tuple(1, skuA, "SNAP", "스냅상품", "EA", 2, "5000", "5000", "10000"),
                        tuple(2, skuB, "SNAP", "스냅상품", "EA", 2, "5000", "5000", "10000"));
        assertThat(orderMapper.findDetail(Long.MAX_VALUE)).isEmpty();
        assertThat(orderMapper.findItems(Long.MAX_VALUE)).isEmpty();
    }

    @Test
    @DisplayName("거래처별 판매 존재: 상태와 무관(취소만 있어도 true), 판매 없는 거래처 false")
    void existsByCustomer() {
        long withCanceled = newCustomer();
        insertOrder(withCanceled, "2026-12-01", SalesOrderStatus.CANCELED, 11000, null);

        assertThat(orderMapper.existsByCustomer(withCanceled)).isTrue();
        assertThat(orderMapper.existsByCustomer(newCustomer())).isFalse();
    }

    // ===== 지난번 판매 단가 (T09-07) =====

    @Test
    @DisplayName("지난번 판매 단가: 옵션마다 확정 판매 중 판매일 최신 1건(같은 날이면 늦게 확정) — 임시 저장·취소·다른 거래처·묻지 않은 옵션은 제외, "
            + "기록 없는 옵션은 결과에 없음, 옵션 ID 순")
    void findLastPrices() {
        long customer = newCustomer();
        long other = newCustomer();
        long skuA = newSku("6N", 9000, false, false, SkuStatus.ON_SALE);
        long skuB = newSku("7N", 9000, false, false, SkuStatus.ON_SALE);
        long skuNever = newSku("8N", 9000, false, false, SkuStatus.ON_SALE);
        long skuNotAsked = newSku("9N", 9000, false, false, SkuStatus.ON_SALE);

        // 옵션 A: 11/1 8,000 → 11/20 같은 날 두 건(먼저 확정 7,800 / 나중 확정 7,500) → 더 나중의 임시 저장 1,000·취소 2,000 은 무시
        priced(customer, "2026-11-01", SalesOrderStatus.CONFIRMED, "2026-11-01T01:00:00Z", skuA, 8000);
        priced(customer, "2026-11-20", SalesOrderStatus.CONFIRMED, "2026-11-20T09:00:00Z", skuA, 7500);
        priced(customer, "2026-11-20", SalesOrderStatus.CONFIRMED, "2026-11-20T01:00:00Z", skuA, 7800);
        priced(customer, "2026-12-01", SalesOrderStatus.DRAFT, null, skuA, 1000);
        priced(customer, "2026-12-02", SalesOrderStatus.CANCELED, "2026-12-02T01:00:00Z", skuA, 2000);
        // 옵션 B: 이 거래처는 10/5 9,000 한 건, 다른 거래처의 최신 판매(6,000)는 섞이지 않는다
        long orderB = priced(customer, "2026-10-05", SalesOrderStatus.CONFIRMED, "2026-10-05T01:00:00Z", skuB, 9000);
        priced(other, "2026-12-05", SalesOrderStatus.CONFIRMED, "2026-12-05T01:00:00Z", skuB, 6000);
        priced(customer, "2026-12-06", SalesOrderStatus.CONFIRMED, "2026-12-06T01:00:00Z", skuNotAsked, 100);
        String orderNoB = jdbc.queryForObject("SELECT order_no FROM sales_order WHERE order_id = ?", String.class, orderB);

        List<LastSalePriceResponse> rows = orderMapper.findLastPrices(customer, List.of(skuB, skuNever, skuA));

        assertThat(rows).extracting(LastSalePriceResponse::skuId, r -> r.unitPrice().toPlainString(), LastSalePriceResponse::orderDate)
                .containsExactly(
                        tuple(skuA, "7500", LocalDate.of(2026, 11, 20)),
                        tuple(skuB, "9000", LocalDate.of(2026, 10, 5)));
        assertThat(rows.get(1).orderNo()).isEqualTo(orderNoB);
        assertThat(orderMapper.findLastPrices(other, List.of(skuA))).isEmpty();
        assertThat(orderMapper.findLastPrices(other, List.of(skuB))).extracting(r -> r.unitPrice().toPlainString()).containsExactly("6000");
    }

    // ===== 수정 · 삭제 (T06-02) =====

    @Test
    @DisplayName("잠금: 판매번호·상태·거래처·등록자를 읽는다 — 같은 트랜잭션에서 상태가 바뀐 뒤 다시 불러도 새 값(1차 캐시 안 씀), 없으면 빈 Optional")
    void lockById() {
        long customer = newCustomer();
        long orderId = insertOrder(customer, "2026-12-01", SalesOrderStatus.DRAFT, 11000, 5L);
        String orderNo = jdbc.queryForObject("SELECT order_no FROM sales_order WHERE order_id = ?", String.class, orderId);

        assertThat(orderMapper.lockById(orderId)).contains(new SalesOrderLockRow(orderId, orderNo, SalesOrderStatus.DRAFT, customer, 5L));
        jdbc.update("UPDATE sales_order SET status = 'CONFIRMED', confirmed_at = now() WHERE order_id = ?", orderId);
        assertThat(orderMapper.lockById(orderId)).get().extracting(SalesOrderLockRow::status).isEqualTo(SalesOrderStatus.CONFIRMED);
        assertThat(orderMapper.lockById(Long.MAX_VALUE)).isEmpty();
        long noCreator = insertOrder(customer, "2026-12-01", SalesOrderStatus.DRAFT, 11000, null);
        assertThat(orderMapper.lockById(noCreator)).get().extracting(SalesOrderLockRow::createdBy).isNull();
    }

    @Test
    @DisplayName("머리 수정: 거래처·판매일·금액·메모·수정자/일시만 바뀌고 판매번호·등록자는 그대로, 확정 건은 0행")
    void updateHeader() {
        long customer = newCustomer();
        long changedCustomer = newCustomer();
        long orderId = insertOrder(customer, "2026-12-01", SalesOrderStatus.DRAFT, 11000, 5L);
        long confirmed = insertOrder(customer, "2026-12-01", SalesOrderStatus.CONFIRMED, 11000, 5L);
        String orderNo = jdbc.queryForObject("SELECT order_no FROM sales_order WHERE order_id = ?", String.class, orderId);

        assertThat(orderMapper.updateHeader(orderId, changedCustomer, LocalDate.of(2026, 12, 3), new BigDecimal("22000"),
                new BigDecimal("20000"), new BigDecimal("2000"), "바뀐 메모", NOW.plusHours(1), 9L)).isEqualTo(1);
        assertThat(orderMapper.updateHeader(confirmed, changedCustomer, LocalDate.of(2026, 12, 3), new BigDecimal("22000"),
                new BigDecimal("20000"), new BigDecimal("2000"), "바뀐 메모", NOW.plusHours(1), 9L)).isZero();

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM sales_order WHERE order_id = ?", orderId);
        assertThat(row.get("order_no")).isEqualTo(orderNo);
        assertThat(row.get("customer_id")).isEqualTo(changedCustomer);
        assertThat(row.get("order_date").toString()).isEqualTo("2026-12-03");
        assertThat(row.get("total_amount").toString()).isEqualTo("22000");
        assertThat(row.get("supply_amount").toString()).isEqualTo("20000");
        assertThat(row.get("vat_amount").toString()).isEqualTo("2000");
        assertThat(row.get("memo")).isEqualTo("바뀐 메모");
        assertThat(row.get("status")).isEqualTo("DRAFT");
        assertThat(row.get("created_by")).isEqualTo(5L);
        assertThat(row.get("updated_by")).isEqualTo(9L);
        assertThat(jdbc.queryForObject("SELECT customer_id FROM sales_order WHERE order_id = ?", Long.class, confirmed)).isEqualTo(customer);
    }

    @Test
    @DisplayName("품목 교체: 모두 지운 뒤 같은 옵션·행 번호로 다시 넣어도 유일 제약에 걸리지 않는다")
    void deleteItemsThenInsert() {
        long orderId = insertOrder(newCustomer(), "2026-12-01", SalesOrderStatus.DRAFT, 11000, null);
        long sku = newSku("6N", 9000, false, false, SkuStatus.ON_SALE);
        insertItem(orderId, 1, sku);
        insertItem(orderId, 2, newSku("7N", 9000, false, false, SkuStatus.ON_SALE));

        assertThat(orderMapper.deleteItems(orderId)).isEqualTo(2);
        orderMapper.insertItems(orderId, List.of(new SalesOrderItemValues(1, sku, "NEW", "새상품", null, null, "EA", 3,
                new BigDecimal("9000"), new BigDecimal("9000"), new BigDecimal("27000"))));

        assertThat(orderMapper.findItems(orderId)).extracting(SalesOrderItemResponse::skuCode, SalesOrderItemResponse::quantity)
                .containsExactly(tuple("NEW", 3));
    }

    @Test
    @DisplayName("임시 저장 삭제: 품목까지 함께 지워지고, 확정·취소 건은 지우지 않는다(0행)")
    void deleteDraft() {
        long customer = newCustomer();
        long draft = insertOrder(customer, "2026-12-01", SalesOrderStatus.DRAFT, 11000, null);
        long confirmed = insertOrder(customer, "2026-12-01", SalesOrderStatus.CONFIRMED, 11000, null);
        long canceled = insertOrder(customer, "2026-12-01", SalesOrderStatus.CANCELED, 11000, null);
        insertItem(draft, 1, newSku("6N", 9000, false, false, SkuStatus.ON_SALE));

        assertThat(orderMapper.deleteDraft(draft)).isEqualTo(1);
        assertThat(orderMapper.deleteDraft(confirmed)).isZero();
        assertThat(orderMapper.deleteDraft(canceled)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sales_order_item WHERE order_id = ?", Long.class, draft)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sales_order WHERE order_id IN (?, ?, ?)", Long.class, draft, confirmed, canceled))
                .isEqualTo(2);
    }

    // ===== 확정 · 취소 (T06-03) =====

    @Test
    @DisplayName("확정: 임시 저장만 CONFIRMED + 확정 일시·확정자·수정자 — 확정·취소 건은 0행")
    void confirm() {
        long customer = newCustomer();
        long draft = insertOrder(customer, "2026-12-01", SalesOrderStatus.DRAFT, 11000, 5L);
        long confirmed = insertOrder(customer, "2026-12-01", SalesOrderStatus.CONFIRMED, 11000, 5L);
        long canceled = insertOrder(customer, "2026-12-01", SalesOrderStatus.CANCELED, 11000, 5L);

        assertThat(orderMapper.confirm(draft, NOW, 9L)).isEqualTo(1);
        assertThat(orderMapper.confirm(confirmed, NOW, 9L)).isZero();
        assertThat(orderMapper.confirm(canceled, NOW, 9L)).isZero();

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM sales_order WHERE order_id = ?", draft);
        assertThat(row.get("status")).isEqualTo("CONFIRMED");
        assertThat(row.get("confirmed_by")).isEqualTo(9L);
        assertThat(row.get("updated_by")).isEqualTo(9L);
        assertThat(orderMapper.findDetail(draft).orElseThrow().confirmedAt().toInstant()).isEqualTo(NOW.toInstant());
        assertThat(row.get("canceled_at")).isNull();
    }

    @Test
    @DisplayName("취소: 확정 건만 CANCELED + 취소 일시·취소자·사유 (확정 정보는 그대로) — 임시 저장·취소 건은 0행")
    void cancel() {
        long customer = newCustomer();
        long confirmed = insertOrder(customer, "2026-12-01", SalesOrderStatus.CONFIRMED, 11000, 5L);
        long draft = insertOrder(customer, "2026-12-01", SalesOrderStatus.DRAFT, 11000, 5L);
        long canceled = insertOrder(customer, "2026-12-01", SalesOrderStatus.CANCELED, 11000, 5L);

        assertThat(orderMapper.cancel(confirmed, "거래처 주문 취소", NOW, 9L)).isEqualTo(1);
        assertThat(orderMapper.cancel(draft, "사유", NOW, 9L)).isZero();
        assertThat(orderMapper.cancel(canceled, "사유", NOW, 9L)).isZero();

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM sales_order WHERE order_id = ?", confirmed);
        assertThat(row.get("status")).isEqualTo("CANCELED");
        assertThat(row.get("canceled_by")).isEqualTo(9L);
        assertThat(row.get("cancel_reason")).isEqualTo("거래처 주문 취소");
        assertThat(row.get("confirmed_at")).isNotNull();
        assertThat(row.get("updated_by")).isEqualTo(9L);
        assertThat(jdbc.queryForObject("SELECT cancel_reason FROM sales_order WHERE order_id = ?", String.class, canceled)).isEqualTo("테스트 취소");
    }

    // ===== 도우미 =====

    @Test
    @DisplayName("CSV 줄(T09-04): 목록과 같은 조건·같은 정렬(같은 값이면 최근 등록 먼저), 사업자번호(숫자)·품목 수·공급가액·세액·합계·확정/취소 일시, 한도만큼만")
    void exportRows() {
        long customer = newCustomer();
        jdbc.update("UPDATE customer SET business_no = '1234567890' WHERE customer_id = ?", customer);
        long other = newCustomer();
        long draft = insertOrder(customer, "2026-12-01", SalesOrderStatus.DRAFT, 11000, null);
        insertOrder(customer, "2026-12-05", SalesOrderStatus.CONFIRMED, 22000, null);
        insertOrder(customer, "2026-12-05", SalesOrderStatus.CANCELED, 33000, null);
        insertOrder(customer, "2026-11-30", SalesOrderStatus.CONFIRMED, 11000, null);   // 기간 밖
        insertOrder(other, "2026-12-03", SalesOrderStatus.CONFIRMED, 11000, null);      // 다른 거래처
        insertItem(draft, 1, newSku("6N", 9000, false, false, SkuStatus.ON_SALE));
        insertItem(draft, 2, newSku("7N", 9000, false, false, SkuStatus.ON_SALE));
        SalesOrderSearchCondition cond = condition(null, customer, null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        List<SalesOrderExportRow> rows = orderMapper.exportRows(cond, sort(SalesOrderSortColumn.ORDER_DATE, SortDirection.DESC), 100);

        // 목록 검색과 같은 줄·같은 순서
        assertThat(rows).extracting(SalesOrderExportRow::orderNo)
                .containsExactlyElementsOf(orderMapper.search(cond, sort(SalesOrderSortColumn.ORDER_DATE, SortDirection.DESC), 100, 0)
                        .stream().map(SalesOrderSummaryResponse::orderNo).toList());
        assertThat(rows).extracting(SalesOrderExportRow::status)
                .containsExactly(SalesOrderStatus.CANCELED, SalesOrderStatus.CONFIRMED, SalesOrderStatus.DRAFT);
        SalesOrderExportRow c = rows.get(1);
        assertThat(c.orderDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(c.customerCode()).startsWith("C-");
        assertThat(c.salonName()).isEqualTo("판매매퍼 미용실");
        assertThat(c.businessNo()).isEqualTo("1234567890");
        assertThat(c.supplyAmount()).isEqualByComparingTo("20000");
        assertThat(c.vatAmount()).isEqualByComparingTo("2000");
        assertThat(c.totalAmount()).isEqualByComparingTo("22000");
        assertThat(c.confirmedAt()).isNotNull();
        assertThat(c.canceledAt()).isNull();
        assertThat(rows.get(0).canceledAt()).isNotNull();
        assertThat(rows.get(2).itemCount()).isEqualTo(2);
        assertThat(rows.get(2).confirmedAt()).isNull();
        // 다른 정렬·상태 조건·한도
        assertThat(orderMapper.exportRows(cond, sort(SalesOrderSortColumn.TOTAL_AMOUNT, SortDirection.ASC), 100))
                .extracting(SalesOrderExportRow::totalAmount).extracting(BigDecimal::intValue).containsExactly(11000, 22000, 33000);
        assertThat(orderMapper.exportRows(condition(null, customer, SalesOrderStatus.CONFIRMED, LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 31)), sort(SalesOrderSortColumn.ORDER_DATE, SortDirection.DESC), 100))
                .extracting(SalesOrderExportRow::orderNo).hasSize(1);
        assertThat(orderMapper.exportRows(cond, sort(SalesOrderSortColumn.ORDER_DATE, SortDirection.DESC), 2)).hasSize(2);
        assertThat(rows).extracting(SalesOrderExportRow::orderNo).doesNotContainNull();
    }

    private List<Long> ids(SalesOrderSearchCondition cond, SalesOrderSortColumn column, SortDirection direction) {
        return orderMapper.search(cond, sort(column, direction), 100, 0).stream().map(SalesOrderSummaryResponse::orderId).toList();
    }

    private List<Long> keywordIds(String keyword) {
        return ids(condition(keyword, null, null, null, null), SalesOrderSortColumn.ORDER_DATE, SortDirection.DESC);
    }

    private static SalesOrderSearchCondition condition(String keyword, Long customerId, SalesOrderStatus status, LocalDate from, LocalDate to) {
        return new SalesOrderSearchCondition(LikePattern.escape(keyword), customerId, status, from, to);
    }

    private static Sort<SalesOrderSortColumn> sort(SalesOrderSortColumn column, SortDirection direction) {
        return new Sort<>(column, direction);
    }

    /**
     * 상태별 판매 한 건 (합계는 11의 배수 — 공급가액 = 합계 / 11 × 10). 확정·취소 건은 CHECK 에 맞게 확정 일시·취소 일시/사유를 채운다.
     */
    private long insertOrder(long customerId, String orderDate, SalesOrderStatus status, long total, Long createdBy) {
        long supply = total / 11 * 10;
        return jdbc.queryForObject("""
                        INSERT INTO sales_order (order_no, customer_id, order_date, status, total_amount, supply_amount, vat_amount,
                                                 created_by, confirmed_at, canceled_at, cancel_reason)
                        VALUES (?, ?, CAST(? AS DATE), ?, ?, ?, ?, ?,
                                CASE WHEN ? <> 'DRAFT' THEN now() END,
                                CASE WHEN ? = 'CANCELED' THEN now() END,
                                CASE WHEN ? = 'CANCELED' THEN '테스트 취소' END)
                        RETURNING order_id""",
                Long.class, randomOrderNo(), customerId, orderDate, status.name(), total, supply, total - supply, createdBy,
                status.name(), status.name(), status.name());
    }

    /** 단가를 정한 품목 한 줄짜리 판매 (지난번 판매 단가 테스트용) — 확정 일시를 직접 정해 같은 날 순서를 만든다 */
    private long priced(long customerId, String orderDate, SalesOrderStatus status, String confirmedAt, long skuId, int unitPrice) {
        long orderId = insertOrder(customerId, orderDate, status, 11000, null);
        if (confirmedAt != null) {
            jdbc.update("UPDATE sales_order SET confirmed_at = CAST(? AS TIMESTAMPTZ) WHERE order_id = ?", confirmedAt, orderId);
        }
        jdbc.update("""
                INSERT INTO sales_order_item (order_id, line_no, sku_id, sku_code_snapshot, product_name_snapshot, unit_snapshot,
                                              quantity, base_price, unit_price, amount)
                VALUES (?, 1, ?, 'SNAP', '스냅상품', 'EA', 1, 9000, ?, ?)""", orderId, skuId, unitPrice, unitPrice);
        return orderId;
    }

    /** 품목 한 줄 (수량 2 × 5,000원) */
    private void insertItem(long orderId, int lineNo, long skuId) {
        jdbc.update("""
                INSERT INTO sales_order_item (order_id, line_no, sku_id, sku_code_snapshot, product_name_snapshot, unit_snapshot,
                                              quantity, base_price, unit_price, amount)
                VALUES (?, ?, ?, 'SNAP', '스냅상품', 'EA', 2, 5000, 5000, 10000)""", orderId, lineNo, skuId);
    }

    private long newUser(String name) {
        return jdbc.queryForObject("INSERT INTO app_user (login_id, password_hash, user_name, role) VALUES (?, 'x', ?, 'USER') RETURNING user_id",
                Long.class, "s" + UUID.randomUUID().toString().replace("-", "").substring(0, 12), name);
    }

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
