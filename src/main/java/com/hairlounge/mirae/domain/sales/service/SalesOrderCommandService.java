package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerSaleInfo;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.mapper.SkuSaleInfo;
import com.hairlounge.mirae.domain.product.service.ProductQueryService;
import com.hairlounge.mirae.domain.sales.domain.DocSequenceType;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderCreateRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.mapper.DocSequenceMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderInsertParam;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderItemValues;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderMapper;
import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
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
 * 판매 등록(임시 저장, DRAFT). (T06-01 — F-SAL-01, 설계: docs/menus/M05-sales.md 3·4장, 2026-12-08 사용자 승인 추천안)
 *
 * <p><b>등록 규칙</b></p>
 * <ul>
 *   <li>판매일: 오늘(한국 날짜) 기준 1년 전 ~ 30일 후. 벗어나면 400</li>
 *   <li>거래처: 없거나 삭제됨 404 {@code CUSTOMER_NOT_FOUND}, 비활성 409 {@code CUSTOMER_INACTIVE}</li>
 *   <li>옵션: 없거나 삭제됨(상품 삭제 포함) 404 {@code PRODUCT_SKU_NOT_FOUND}, 판매중지 409 {@code PRODUCT_SKU_STOPPED}
 *       — 어느 줄인지 {@code errors[]} 에 {@code items[n].skuId} 로 모두 알려 준다</li>
 *   <li>단가: 비우면 옵션 판매가(기준가). 직접 입력도 허용하되 기준가와 다르면 기록을 남긴다
 *       (감사 로그 T08-01 전까지 애플리케이션 로그)</li>
 *   <li>같은 옵션이 여러 줄: 단가(비우면 기준가)가 같으면 수량을 합쳐 첫 줄 자리에 한 줄로, 다르면 400.
 *       합친 수량이 99,999 를 넘으면 400</li>
 *   <li>금액은 <b>서버가 계산</b>한다 — 금액 = 수량 × 단가, 합계 = Σ 금액(부가세 포함 단가),
 *       공급가액 = round(합계 / 1.1) (반올림), 세액 = 합계 − 공급가액. 합계가 12자리를 넘으면 400</li>
 *   <li>판매번호: {@code SO-} + 판매일 + {@code -} + 그날 순번 4자리 (doc_sequence 채번 — 동시 등록에도 안 겹침,
 *       롤백되면 그 번호는 비고 다시 쓰지 않는다)</li>
 *   <li>재고는 건드리지 않는다 — 차감은 확정(T06-03) 때. 확정 때 옵션·거래처 상태와 재고를 다시 검사한다</li>
 * </ul>
 *
 * <p>거래처·옵션 정보는 각 도메인 서비스로 읽는다 (다른 도메인 Mapper 를 직접 쓰지 않는다).</p>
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
    private final Clock clock;

    public SalesOrderCommandService(SalesOrderMapper orderMapper, DocSequenceMapper sequenceMapper,
                                    CustomerQueryService customerQueryService, ProductQueryService productQueryService,
                                    Clock clock) {
        this.orderMapper = orderMapper;
        this.sequenceMapper = sequenceMapper;
        this.customerQueryService = customerQueryService;
        this.productQueryService = productQueryService;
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
        checkOrderDate(request.orderDate());
        CustomerSaleInfo customer = orderableCustomer(request.customerId());
        Map<Long, SkuSaleInfo> skus = orderableSkus(request.items());
        List<SalesOrderItemValues> items = mergeLines(request.items(), skus);

        BigDecimal total = items.stream().map(SalesOrderItemValues::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.compareTo(MAX_TOTAL) > 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("items", "합계 금액이 너무 큽니다. 최대 999,999,999,999원까지 등록할 수 있습니다.")));
        }
        BigDecimal supply = supplyAmount(total);
        BigDecimal vat = total.subtract(supply);

        String orderNo = nextOrderNo(request.orderDate());
        SalesOrderInsertParam param = new SalesOrderInsertParam(orderNo, customer.customerId(), request.orderDate(), total,
                supply, vat, blankToNull(request.memo()), OffsetDateTime.now(clock), actorId);
        orderMapper.insert(param);
        long orderId = param.getOrderId();
        orderMapper.insertItems(orderId, items);

        log.info("판매 등록: orderId={}, orderNo={}, customerId={}, items={}, total={}, by={}",
                orderId, orderNo, customer.customerId(), items.size(), total, actorId);
        for (SalesOrderItemValues item : items) {
            if (item.priceChanged()) {
                // TODO(T08-01): audit_log 테이블에 기록 (지금은 애플리케이션 로그)
                log.info("판매 단가 직접 변경: orderId={}, orderNo={}, skuId={}, basePrice={}, unitPrice={}, by={}",
                        orderId, orderNo, item.skuId(), item.basePrice(), item.unitPrice(), actorId);
            }
        }

        return new SalesOrderResponse(orderId, orderNo, SalesOrderStatus.DRAFT, customer.customerId(),
                customer.customerCode(), customer.salonName(), request.orderDate(), total, supply, vat,
                param.getMemo(), items.stream().map(SalesOrderItemResponse::of).toList());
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
