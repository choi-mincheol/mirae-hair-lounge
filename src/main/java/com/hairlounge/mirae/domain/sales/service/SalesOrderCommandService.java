package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerSaleInfo;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.domain.inventory.dto.StockChangeLine;
import com.hairlounge.mirae.domain.inventory.service.InventoryCommandService;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.mapper.SkuSaleInfo;
import com.hairlounge.mirae.domain.product.service.ProductQueryService;
import com.hairlounge.mirae.domain.sales.domain.DocSequenceType;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderCreateRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderInput;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderStatusRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderUpdateRequest;
import com.hairlounge.mirae.domain.sales.mapper.DocSequenceMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderInsertParam;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderItemValues;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderLockRow;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderMapper;
import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 판매 등록(임시 저장, DRAFT)·수정·삭제·확정·취소. (T06-01 — F-SAL-01 등록, T06-02 — F-SAL-03 수정·삭제, T06-03 — F-SAL-04·05 확정·취소,
 * 설계: docs/menus/M05-sales.md 3·4장, 2026-12-08 사용자 승인 추천안)
 *
 * <p><b>등록·수정 공통 규칙</b> ({@link #prepare})</p>
 * <ul>
 *   <li>판매일: 오늘(한국 날짜) 기준 1년 전 ~ 30일 후. 벗어나면 400</li>
 *   <li>거래처: 없거나 삭제됨 404 {@code CUSTOMER_NOT_FOUND}, 비활성 409 {@code CUSTOMER_INACTIVE}</li>
 *   <li>옵션: 없거나 삭제됨(상품 삭제 포함) 404 {@code PRODUCT_SKU_NOT_FOUND}, 판매중지 409 {@code PRODUCT_SKU_STOPPED}
 *       — 어느 줄인지 {@code errors[]} 에 {@code items[n].skuId} 로 모두 알려 준다</li>
 *   <li>단가: 비우면 옵션 판매가(기준가). 직접 입력도 허용하되 기준가와 다르면 기록을 남긴다
 *       (감사 로그 detail 의 {@code priceOverrides} + 애플리케이션 로그 — T08-01)</li>
 *   <li>같은 옵션이 여러 줄: 단가(비우면 기준가)가 같으면 수량을 합쳐 첫 줄 자리에 한 줄로, 다르면 400.
 *       합친 수량이 99,999 를 넘으면 400</li>
 *   <li>금액은 <b>서버가 계산</b>한다 — 금액 = 수량 × 단가, 합계 = Σ 금액(부가세 포함 단가),
 *       공급가액 = round(합계 / 1.1) (반올림), 세액 = 합계 − 공급가액. 합계가 12자리를 넘으면 400</li>
 *   <li>판매번호: {@code SO-} + 판매일 + {@code -} + 그날 순번 4자리 (doc_sequence 채번 — 동시 등록에도 안 겹침,
 *       롤백되면 그 번호는 비고 다시 쓰지 않는다)</li>
 *   <li>재고는 건드리지 않는다 — 차감은 확정(T06-03) 때. 확정 때 옵션·거래처 상태와 재고를 다시 검사한다</li>
 * </ul>
 *
 * <p><b>수정·삭제</b> (T06-02): 임시 저장(DRAFT) 건만. 판매 행을 잠그고({@code FOR UPDATE}) 상태를 확인한 뒤 바꾼다 —
 * 같은 판매를 동시에 수정·확정해도 한쪽은 잠금을 기다렸다가 바뀐 상태를 보고 409 를 받는다.
 * 수정은 전체 교체(품목을 모두 지우고 다시 저장), 판매번호는 바꾸지 않는다(판매일이 바뀌어도 — 2026-12-08 사용자 결정).
 * 권한은 로그인 사용자 누구나 (설계서 — 본인 건 제한은 취소에만, 2026-12-08 사용자 결정).</p>
 *
 * <p><b>확정·취소</b> (T06-03, {@link #changeStatus}): 판매 행 잠금 → 상태 전이 확인(DRAFT→CONFIRMED, CONFIRMED→CANCELED 만, 아니면 409)
 * → 확정은 거래처·옵션 재검사 후 재고 차감, 취소는 권한(일반 사용자는 본인 등록 건만, 403) 확인 후 재고 복원
 * → 상태 저장. 재고는 {@code InventoryCommandService} 가 옵션 ID 순으로 잠그고 바꾼다. 잠금 순서는 항상 판매 행 → 재고 행.
 * 재고가 부족하면 아무것도 바뀌지 않는다(같은 트랜잭션, 판단을 마친 뒤에 변경). 취소 기한은 없다 (2026-12-08 사용자 결정).</p>
 *
 * <p>거래처·옵션 정보는 각 도메인 서비스로 읽는다 (다른 도메인 Mapper 를 직접 쓰지 않는다).</p>
 *
 * <p><b>감사 로그</b> (T08-01, 업무와 같은 트랜잭션 — 기록이 실패하면 업무도 취소): 등록 {@code CREATE}, 수정 {@code UPDATE}
 * (거래처·판매일·합계·품목·메모의 변경 전·후, 메모는 값 없이 "바뀌었음" 만, 바뀐 것이 없으면 기록 안 함), 삭제 {@code DELETE},
 * 확정 {@code CONFIRM}, 취소 {@code CANCEL}(사유). 단가 직접 변경 줄은 {@code priceOverrides} 로 함께 남긴다.</p>
 */
@Service
@Transactional
public class SalesOrderCommandService {

    private static final Logger log = LoggerFactory.getLogger(SalesOrderCommandService.class);

    /** 판매번호 접두어 */
    static final String ORDER_NO_PREFIX = "SO-";

    /** 판매일 허용 범위 — 과거 1년, 미래 30일 (승인 추천안) */
    static final int ORDER_DATE_PAST_YEARS = 1;
    static final int ORDER_DATE_FUTURE_DAYS = 30;

    /** 합계 최대값 — DB NUMERIC(12,0) */
    static final BigDecimal MAX_TOTAL = new BigDecimal("999999999999");

    /** 같은 옵션 줄을 합친 수량의 최대값 — DB CHECK 1~99,999 */
    static final int MAX_QUANTITY = 99999;

    private static final DateTimeFormatter ORDER_NO_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final BigDecimal TEN = BigDecimal.TEN;
    private static final BigDecimal ELEVEN = BigDecimal.valueOf(11);

    private final SalesOrderMapper orderMapper;
    private final DocSequenceMapper sequenceMapper;
    private final CustomerQueryService customerQueryService;
    private final ProductQueryService productQueryService;
    private final SalesOrderQueryService queryService;
    private final InventoryCommandService inventoryCommandService;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public SalesOrderCommandService(SalesOrderMapper orderMapper, DocSequenceMapper sequenceMapper,
                                    CustomerQueryService customerQueryService, ProductQueryService productQueryService,
                                    SalesOrderQueryService queryService, InventoryCommandService inventoryCommandService,
                                    AuditLogger auditLogger, Clock clock) {
        this.orderMapper = orderMapper;
        this.sequenceMapper = sequenceMapper;
        this.customerQueryService = customerQueryService;
        this.productQueryService = productQueryService;
        this.queryService = queryService;
        this.inventoryCommandService = inventoryCommandService;
        this.auditLogger = auditLogger;
        this.clock = clock;
    }

    /**
     * 판매를 임시 저장(DRAFT)한다.
     *
     * @param actorId 등록하는 사용자 ID (등록자 — 일반 사용자의 취소 권한 판단 기준, T06-03)
     * @return 등록된 판매 (서버가 계산한 금액·판매번호·품목 스냅샷)
     * @throws BusinessException 400 판매일 범위·같은 옵션 단가 다름·수량 합계·합계 한도 /
     *                           404 {@code CUSTOMER_NOT_FOUND}·{@code PRODUCT_SKU_NOT_FOUND} /
     *                           409 {@code CUSTOMER_INACTIVE}·{@code PRODUCT_SKU_STOPPED}
     */
    public SalesOrderResponse create(long actorId, SalesOrderCreateRequest request) {
        Prepared p = prepare(request);
        String orderNo = nextOrderNo(request.orderDate());
        SalesOrderInsertParam param = new SalesOrderInsertParam(orderNo, p.customer().customerId(), request.orderDate(),
                p.total(), p.supply(), p.vat(), p.memo(), OffsetDateTime.now(clock), actorId);
        orderMapper.insert(param);
        long orderId = param.getOrderId();
        orderMapper.insertItems(orderId, p.items());

        log.info("판매 등록: orderId={}, orderNo={}, customerId={}, items={}, total={}, by={}",
                orderId, orderNo, p.customer().customerId(), p.items().size(), p.total(), actorId);
        logPriceChanges(orderId, orderNo, p.items(), actorId);
        SalesOrderResponse created = queryService.detail(orderId);
        auditLogger.record(actorId, AuditAction.CREATE, AuditTargetType.SALES_ORDER, orderId, identify(created)
                .value("orderDate", created.orderDate()).value("totalAmount", created.totalAmount())
                .value("itemCount", created.items().size()).value("priceOverrides", priceOverrides(p.items())));
        return created;
    }

    // ===== 수정 · 삭제 (T06-02) =====

    /**
     * 임시 저장 판매를 전체 수정한다 — 거래처·판매일·메모·품목을 바꾸고 금액을 다시 계산한다. 판매번호는 그대로.
     *
     * @return 수정된 판매 상세
     * @throws BusinessException 404 {@code SALES_ORDER_NOT_FOUND} / 409 {@code INVALID_ORDER_STATUS} 확정·취소 건 /
     *                           그 밖의 오류는 등록과 같다
     */
    public SalesOrderResponse update(long actorId, long orderId, SalesOrderUpdateRequest request) {
        // 없는 판매·확정 건이 입력 오류(400)보다 먼저 알려지도록 잠금·상태 확인을 앞에 둔다
        requireDraft(orderId, "확정·취소된 판매는 수정할 수 없습니다.");
        Prepared p = prepare(request);
        SalesOrderResponse before = queryService.detail(orderId);   // 감사 로그의 변경 전 값 (잠근 뒤라 최신)
        orderMapper.updateHeader(orderId, p.customer().customerId(), request.orderDate(), p.total(), p.supply(), p.vat(),
                p.memo(), OffsetDateTime.now(clock), actorId);
        orderMapper.deleteItems(orderId);
        orderMapper.insertItems(orderId, p.items());

        log.info("판매 수정: orderId={}, customerId={}, items={}, total={}, by={}",
                orderId, p.customer().customerId(), p.items().size(), p.total(), actorId);
        logPriceChanges(orderId, null, p.items(), actorId);
        SalesOrderResponse after = queryService.detail(orderId);
        AuditChanges changes = identify(after)
                .change("customerCode", before.customerCode(), after.customerCode())
                .change("orderDate", before.orderDate(), after.orderDate())
                .change("totalAmount", before.totalAmount(), after.totalAmount())
                .change("items", itemSummary(before.items()), itemSummary(after.items()))
                .changeHidden("memo", before.memo(), after.memo());
        if (changes.hasChanges()) {
            auditLogger.record(actorId, AuditAction.UPDATE, AuditTargetType.SALES_ORDER, orderId,
                    changes.value("priceOverrides", priceOverrides(p.items())));
        }
        return after;
    }

    /**
     * 임시 저장 판매를 삭제한다 (물리 삭제 — 품목도 함께).
     *
     * @throws BusinessException 404 {@code SALES_ORDER_NOT_FOUND} / 409 {@code INVALID_ORDER_STATUS} 확정·취소 건
     */
    public void delete(long actorId, long orderId) {
        requireDraft(orderId, "확정·취소된 판매는 삭제할 수 없습니다. 확정 건은 취소해 주세요.");
        SalesOrderResponse before = queryService.detail(orderId);   // 지운 뒤에도 무엇이었는지 알 수 있게 감사 로그에 남길 값
        orderMapper.deleteDraft(orderId);
        auditLogger.record(actorId, AuditAction.DELETE, AuditTargetType.SALES_ORDER, orderId, identify(before)
                .value("orderDate", before.orderDate()).value("totalAmount", before.totalAmount())
                .value("itemCount", before.items().size()));
        log.info("판매 삭제(임시 저장): orderId={}, by={}", orderId, actorId);
    }

    /** 판매 행을 잠그고 DRAFT 인지 확인한다 — 없으면 404, DRAFT 가 아니면 409 (문구는 작업별) */
    private void requireDraft(long orderId, String notDraftMessage) {
        if (lock(orderId).status() != SalesOrderStatus.DRAFT) {
            throw new BusinessException(ErrorCode.INVALID_ORDER_STATUS, notDraftMessage);
        }
    }

    /** 판매 행을 잠근다 — 없으면 404 */
    private SalesOrderLockRow lock(long orderId) {
        return orderMapper.lockById(orderId).orElseThrow(() -> new BusinessException(ErrorCode.SALES_ORDER_NOT_FOUND));
    }

    // ===== 확정 · 취소 (T06-03) =====

    /**
     * 판매 상태를 바꾼다 — 확정(재고 차감) 또는 취소(재고 복원).
     *
     * @param actorId 처리자 ID (확정자·취소자)
     * @param admin   처리자가 관리자인가 (관리자는 남이 등록한 판매도 취소할 수 있다)
     * @return 바뀐 판매 상세
     * @throws BusinessException 400 {@code INVALID_INPUT} 상태·사유 조합 / 404 {@code SALES_ORDER_NOT_FOUND} /
     *                           403 {@code ACCESS_DENIED} 일반 사용자가 남의 판매 취소 /
     *                           409 {@code INVALID_ORDER_STATUS} 허용되지 않는 전이, {@code CUSTOMER_INACTIVE},
     *                           {@code PRODUCT_SKU_STOPPED}(판매중지·삭제 옵션 — 줄 위치), {@code INSUFFICIENT_STOCK}(부족 줄 모두)
     */
    public SalesOrderResponse changeStatus(long actorId, boolean admin, long orderId, SalesOrderStatusRequest request) {
        String reason = checkStatusRequest(request);
        SalesOrderLockRow order = lock(orderId);
        if (request.status() == SalesOrderStatus.CONFIRMED) {
            confirm(actorId, order);
        } else {
            cancel(actorId, admin, order, reason);
        }
        SalesOrderResponse changed = queryService.detail(orderId);
        auditLogger.record(actorId,
                request.status() == SalesOrderStatus.CONFIRMED ? AuditAction.CONFIRM : AuditAction.CANCEL,
                AuditTargetType.SALES_ORDER, orderId, identify(changed)
                        .change("status", order.status(), changed.status())
                        .value("totalAmount", changed.totalAmount()).value("itemCount", changed.items().size())
                        .value("cancelReason", reason));
        return changed;
    }

    // ===== 감사 로그 상세 (T08-01) =====

    /** 판매 식별 정보 — 판매번호·거래처 (지운 뒤에도 알아볼 수 있게) */
    private static AuditChanges identify(SalesOrderResponse order) {
        return AuditChanges.create().target("orderNo", order.orderNo())
                .target("customerCode", order.customerCode()).target("salonName", order.salonName());
    }

    /** 품목 요약 — "옵션코드 수량×단가" 줄 목록 (수정 전·후 비교용) */
    private static List<String> itemSummary(List<SalesOrderItemResponse> items) {
        return items.stream().map(i -> i.skuCode() + " " + i.quantity() + "×" + i.unitPrice().toPlainString()).toList();
    }

    /** 단가를 기준가와 다르게 입력한 줄 (없으면 null — 상세에 넣지 않는다) */
    private static List<Map<String, Object>> priceOverrides(List<SalesOrderItemValues> items) {
        List<Map<String, Object>> rows = items.stream().filter(SalesOrderItemValues::priceChanged)
                .map(i -> Map.<String, Object>of("skuCode", i.skuCode(), "basePrice", i.basePrice(), "unitPrice", i.unitPrice()))
                .toList();
        return rows.isEmpty() ? null : rows;
    }

    /** 상태·사유 조합 검사 (400) — 정리된 취소 사유를 돌려준다 (확정이면 null) */
    private static String checkStatusRequest(SalesOrderStatusRequest request) {
        String reason = blankToNull(request.cancelReason());
        String error = switch (request.status()) {
            case DRAFT -> "임시 저장으로는 바꿀 수 없습니다. 확정(CONFIRMED) 또는 취소(CANCELED)를 선택해 주세요.";
            case CONFIRMED -> reason != null ? "확정에는 취소 사유를 넣지 않습니다." : null;
            case CANCELED -> reason == null ? "취소 사유를 입력해 주세요." : null;
        };
        if (error != null) {
            String field = request.status() == SalesOrderStatus.DRAFT ? "status" : "cancelReason";
            throw new BusinessException(ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail(field, error)));
        }
        return reason;
    }

    /**
     * 확정: DRAFT 만 → 거래처 비활성 409 → 옵션 판매중지·삭제 409(줄 위치) → 재고 차감(부족 409) → 확정 저장.
     * 판매일 범위는 다시 보지 않는다 — 예전에 저장해 둔 건도 확정할 수 있게 (2026-12-08 사용자 결정).
     */
    private void confirm(long actorId, SalesOrderLockRow order) {
        if (order.status() != SalesOrderStatus.DRAFT) {
            throw new BusinessException(ErrorCode.INVALID_ORDER_STATUS, order.status() == SalesOrderStatus.CONFIRMED
                    ? "이미 확정된 판매입니다." : "취소된 판매는 확정할 수 없습니다.");
        }
        CustomerSaleInfo customer = customerQueryService.findForSale(order.customerId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
        if (customer.status() != CustomerStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.CUSTOMER_INACTIVE,
                    "비활성 거래처의 판매는 확정할 수 없습니다. 거래처를 거래중으로 바꾼 뒤 확정해 주세요.");
        }
        List<SalesOrderItemResponse> items = orderMapper.findItems(order.orderId());
        checkSkusStillOnSale(items);

        inventoryCommandService.saleOut(order.orderId(), order.orderNo(), stockLines(items), actorId);
        orderMapper.confirm(order.orderId(), OffsetDateTime.now(clock), actorId);
        log.info("판매 확정: orderId={}, orderNo={}, items={}, by={}", order.orderId(), order.orderNo(), items.size(), actorId);
    }

    /**
     * 취소: 권한(일반 사용자는 본인 등록 건만 — 상태보다 먼저 확인해 남의 판매 상태를 드러내지 않음) → CONFIRMED 만 → 재고 복원 → 취소 저장.
     */
    private void cancel(long actorId, boolean admin, SalesOrderLockRow order, String reason) {
        if (!admin && !Long.valueOf(actorId).equals(order.createdBy())) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "본인이 등록한 판매만 취소할 수 있습니다. 관리자에게 요청해 주세요.");
        }
        if (order.status() != SalesOrderStatus.CONFIRMED) {
            throw new BusinessException(ErrorCode.INVALID_ORDER_STATUS, order.status() == SalesOrderStatus.CANCELED
                    ? "이미 취소된 판매입니다." : "임시 저장 판매는 취소하지 않고 삭제합니다.");
        }
        List<SalesOrderItemResponse> items = orderMapper.findItems(order.orderId());
        inventoryCommandService.saleCancelIn(order.orderId(), order.orderNo(), stockLines(items), actorId);
        orderMapper.cancel(order.orderId(), reason, OffsetDateTime.now(clock), actorId);
        log.info("판매 취소: orderId={}, orderNo={}, items={}, reason={}, by={}",
                order.orderId(), order.orderNo(), items.size(), reason, actorId);
    }

    /** 확정 전 옵션 재검사 — 삭제(상품 삭제 포함)·판매중지 줄을 모두 모아 409 {@code PRODUCT_SKU_STOPPED} */
    private void checkSkusStillOnSale(List<SalesOrderItemResponse> items) {
        Map<Long, SkuSaleInfo> skus = productQueryService.findSaleInfo(items.stream().map(SalesOrderItemResponse::skuId).toList());
        List<FieldErrorDetail> errors = new ArrayList<>();
        for (SalesOrderItemResponse item : items) {
            SkuSaleInfo sku = skus.get(item.skuId());
            if (sku == null) {
                errors.add(new FieldErrorDetail(skuField(item.lineNo() - 1), "삭제된 옵션입니다. (" + item.skuCode() + ")"));
            } else if (sku.status() != SkuStatus.ON_SALE) {
                errors.add(new FieldErrorDetail(skuField(item.lineNo() - 1), "판매중지된 옵션입니다. (" + item.skuCode() + ")"));
            }
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.PRODUCT_SKU_STOPPED,
                    "판매할 수 없는 옵션이 있어 확정할 수 없습니다. 판매를 수정해 품목을 바꿔 주세요.", errors);
        }
    }

    /** 판매 품목 → 재고 변경 줄 (부족하면 items[줄].quantity 로, 이름은 스냅샷 상품명·옵션명) */
    private static List<StockChangeLine> stockLines(List<SalesOrderItemResponse> items) {
        return items.stream()
                .map(item -> new StockChangeLine(item.skuId(), item.quantity(), "items[" + (item.lineNo() - 1) + "].quantity",
                        item.optionName() == null ? item.productName() : item.productName() + " " + item.optionName()))
                .toList();
    }

    // ===== 등록·수정 공통 =====

    /**
     * 등록·수정 요청을 검사하고 저장할 값으로 정리한다 — 판매일 범위 → 거래처 → 옵션 → 같은 옵션 줄 합치기 → 금액 계산.
     */
    private Prepared prepare(SalesOrderInput input) {
        checkOrderDate(input.orderDate());
        CustomerSaleInfo customer = orderableCustomer(input.customerId());
        Map<Long, SkuSaleInfo> skus = orderableSkus(input.items());
        List<SalesOrderItemValues> items = mergeLines(input.items(), skus);

        BigDecimal total = items.stream().map(SalesOrderItemValues::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.compareTo(MAX_TOTAL) > 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("items", "합계 금액이 너무 큽니다. 최대 999,999,999,999원까지 등록할 수 있습니다.")));
        }
        BigDecimal supply = supplyAmount(total);
        return new Prepared(customer, items, total, supply, total.subtract(supply), blankToNull(input.memo()));
    }

    /** 단가를 기준가와 다르게 입력한 줄을 애플리케이션 로그에 남긴다 (orderNo 는 등록 때만) — 감사 로그에는 priceOverrides 로 */
    private static void logPriceChanges(long orderId, String orderNo, List<SalesOrderItemValues> items, long actorId) {
        for (SalesOrderItemValues item : items) {
            if (item.priceChanged()) {
                log.info("판매 단가 직접 변경: orderId={}, orderNo={}, skuId={}, basePrice={}, unitPrice={}, by={}",
                        orderId, orderNo, item.skuId(), item.basePrice(), item.unitPrice(), actorId);
            }
        }
    }

    /** 검사·계산을 마친 저장 값 */
    private record Prepared(CustomerSaleInfo customer, List<SalesOrderItemValues> items, BigDecimal total,
                            BigDecimal supply, BigDecimal vat, String memo) {
    }

    // ===== 검사 =====

    /** 판매일은 오늘(한국 날짜) 기준 1년 전 ~ 30일 후 */
    private void checkOrderDate(LocalDate orderDate) {
        LocalDate today = BusinessTime.today(clock);
        if (orderDate.isBefore(today.minusYears(ORDER_DATE_PAST_YEARS))
                || orderDate.isAfter(today.plusDays(ORDER_DATE_FUTURE_DAYS))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("orderDate", "판매일은 1년 전부터 30일 후까지 입력할 수 있습니다.")));
        }
    }

    /** 삭제되지 않은 거래중 거래처 — 없으면 404, 비활성이면 409 */
    private CustomerSaleInfo orderableCustomer(long customerId) {
        CustomerSaleInfo customer = customerQueryService.findForSale(customerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
        if (customer.status() == CustomerStatus.INACTIVE) {
            throw new BusinessException(ErrorCode.CUSTOMER_INACTIVE);
        }
        return customer;
    }

    /**
     * 품목의 옵션을 한 번에 읽고 판매 가능한지 본다. 문제 있는 줄을 모두 모아 한 번에 알려 준다.
     * 없는 옵션(404)이 있으면 판매중지(409)보다 먼저 알린다.
     */
    private Map<Long, SkuSaleInfo> orderableSkus(List<SalesOrderItemRequest> lines) {
        Set<Long> skuIds = new LinkedHashSet<>();
        lines.forEach(line -> skuIds.add(line.skuId()));
        Map<Long, SkuSaleInfo> skus = productQueryService.findSaleInfo(skuIds);

        List<FieldErrorDetail> missing = new ArrayList<>();
        List<FieldErrorDetail> stopped = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            SkuSaleInfo sku = skus.get(lines.get(i).skuId());
            if (sku == null) {
                missing.add(new FieldErrorDetail(skuField(i), "없거나 삭제된 옵션입니다."));
            } else if (sku.status() == SkuStatus.STOPPED) {
                stopped.add(new FieldErrorDetail(skuField(i), "판매중지된 옵션입니다. (" + sku.skuCode() + ")"));
            }
        }
        if (!missing.isEmpty()) {
            throw new BusinessException(ErrorCode.PRODUCT_SKU_NOT_FOUND, "판매할 수 없는 옵션이 있습니다. 품목을 확인해 주세요.", missing);
        }
        if (!stopped.isEmpty()) {
            throw new BusinessException(ErrorCode.PRODUCT_SKU_STOPPED, null, stopped);
        }
        return skus;
    }

    /**
     * 요청 줄을 저장할 품목으로 정리한다 — 단가 결정(비우면 기준가), 같은 옵션 줄 합치기, 행 번호 다시 매기기, 금액 계산.
     * 합친 줄은 그 옵션이 처음 나온 자리에 둔다 (화면 순서 유지).
     */
    private static List<SalesOrderItemValues> mergeLines(List<SalesOrderItemRequest> lines, Map<Long, SkuSaleInfo> skus) {
        // 옵션 ID → [처음 나온 줄 번호(0부터), 단가, 합친 수량]
        Map<Long, MergedLine> merged = new LinkedHashMap<>();
        List<FieldErrorDetail> errors = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            SalesOrderItemRequest line = lines.get(i);
            SkuSaleInfo sku = skus.get(line.skuId());
            BigDecimal unitPrice = line.unitPrice() != null ? line.unitPrice() : sku.salePrice();
            MergedLine first = merged.get(line.skuId());
            if (first == null) {
                merged.put(line.skuId(), new MergedLine(i, unitPrice, line.quantity()));
            } else if (first.unitPrice.compareTo(unitPrice) != 0) {
                errors.add(new FieldErrorDetail("items[" + i + "].unitPrice",
                        "같은 옵션이 " + (first.firstIndex + 1) + "번 줄과 단가가 다릅니다. 한 줄로 입력해 주세요."));
            } else {
                first.quantity += line.quantity();
                if (first.quantity > MAX_QUANTITY) {
                    errors.add(new FieldErrorDetail("items[" + i + "].quantity",
                            "같은 옵션의 수량 합계는 99,999 이하여야 합니다."));
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null, errors);
        }

        List<SalesOrderItemValues> items = new ArrayList<>(merged.size());
        int lineNo = 1;
        for (Map.Entry<Long, MergedLine> entry : merged.entrySet()) {
            SkuSaleInfo sku = skus.get(entry.getKey());
            MergedLine m = entry.getValue();
            BigDecimal amount = m.unitPrice.multiply(BigDecimal.valueOf(m.quantity));
            items.add(new SalesOrderItemValues(lineNo++, sku.skuId(), sku.skuCode(), sku.productName(), sku.optionName(),
                    sku.spec(), sku.unit().name(), m.quantity, sku.salePrice(), m.unitPrice, amount));
        }
        return items;
    }

    // ===== 계산 · 채번 =====

    /**
     * 공급가액 = round(합계 / 1.1) — 부가세 포함 단가 기준(요구사항 Q1). 반올림(HALF_UP).
     * 1.1 대신 ×10/11 로 계산해 소수 표현 오차 없이 같은 값을 얻는다.
     */
    static BigDecimal supplyAmount(BigDecimal total) {
        return total.multiply(TEN).divide(ELEVEN, 0, RoundingMode.HALF_UP);
    }

    /** 판매번호 SO-yyyyMMdd-0001 — 판매일 기준, 그날 순번 (4자리, 넘으면 자릿수가 늘어남) */
    private String nextOrderNo(LocalDate orderDate) {
        int seq = sequenceMapper.next(DocSequenceType.SALES_ORDER, orderDate);
        return ORDER_NO_PREFIX + orderDate.format(ORDER_NO_DATE) + "-" + String.format("%04d", seq);
    }

    private static String skuField(int index) {
        return "items[" + index + "].skuId";
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 같은 옵션을 합치는 동안의 임시 값 */
    private static final class MergedLine {
        private final int firstIndex;
        private final BigDecimal unitPrice;
        private int quantity;

        private MergedLine(int firstIndex, BigDecimal unitPrice, int quantity) {
            this.firstIndex = firstIndex;
            this.unitPrice = unitPrice;
            this.quantity = quantity;
        }
    }
}
