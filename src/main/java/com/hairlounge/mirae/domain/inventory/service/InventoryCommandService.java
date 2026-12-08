package com.hairlounge.mirae.domain.inventory.service;

import com.hairlounge.mirae.domain.inventory.domain.InventoryRefType;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionRequest;
import com.hairlounge.mirae.domain.inventory.dto.StockChangeLine;
import com.hairlounge.mirae.domain.inventory.dto.InventoryResponse;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionResponse;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryMapper;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryStock;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionInsertParam;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionMapper;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 재고 변경 (설계: docs/menus/M06-inventory.md 1장, docs/tables/inventory.md).
 *
 * <ul>
 *   <li>{@link #openStock} (T05-01): 옵션을 만들 때 재고 행(0개)을 같은 트랜잭션에서 만든다 — "옵션마다 재고 행 1개"</li>
 *   <li>{@link #ensureNoStock} (T05-01): 상품·옵션 삭제 전에 재고 행을 잠그고 재고가 0 인지 확인한다 (F-PRD-06)</li>
 *   <li>{@link #record} (T05-02): 입고·조정 등록 — 재고 행 잠금 → 옵션 삭제 여부 → 새 수량 검증 → 현재고 변경 + 이력 1건 (F-INV-02·03)</li>
 *   <li>{@link #saleOut} (T06-03): 판매 확정 — 여러 옵션 재고 행을 ID 순으로 잠그고, 부족한 줄을 모두 모아 409, 아니면 차감 + 이력 {@code SALE_OUT}</li>
 *   <li>{@link #saleCancelIn} (T06-03): 판매 취소 — 같은 순서로 잠그고 복원 + 이력 {@code SALE_CANCEL_IN}</li>
 * </ul>
 *
 * <p>모든 재고 변경은 같은 재고 행을 {@code FOR UPDATE} 로 잠그므로, 입고·조정·삭제 확인(·판매 확정 T06)이 동시에 와도 한 줄로 처리된다.
 * 호출하는 쪽의 트랜잭션에 참여한다 (기본 전파 REQUIRED).</p>
 *
 * <p><b>감사 로그</b> (T08-01b, 규칙: docs/menus/M09-system.md 1.1): {@link #record} 의 입고는 {@code CREATE}, 조정(증가·감소)은
 * {@code ADJUST} 로 {@code INVENTORY}(대상 ID = 옵션 ID)에 업무와 같은 트랜잭션으로 남긴다 — 옵션 코드·상품명·옵션명, 재고 전→후,
 * 유형·수량·사유·매입처·재고 이력 번호, 메모는 있음만(내용 없음). 수량 0 재고 행 생성({@link #openStock})과
 * 판매 확정·취소의 재고 변동은 기록하지 않는다 (판매 {@code CONFIRM}·{@code CANCEL} 기록이 대신 — 2026-12-08 결정).
 * 재고 이력(원장)과 애플리케이션 로그도 그대로 남긴다.</p>
 */
@Service
@Transactional
public class InventoryCommandService {

    private static final Logger log = LoggerFactory.getLogger(InventoryCommandService.class);

    /** 오류 문구에 나열할 옵션 수 상한 (옵션이 많은 상품) */
    private static final int MAX_LISTED_SKUS = 5;

    private final InventoryMapper inventoryMapper;
    private final InventoryTransactionMapper transactionMapper;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public InventoryCommandService(InventoryMapper inventoryMapper, InventoryTransactionMapper transactionMapper,
                                   AuditLogger auditLogger, Clock clock) {
        this.inventoryMapper = inventoryMapper;
        this.transactionMapper = transactionMapper;
        this.auditLogger = auditLogger;
        this.clock = clock;
    }

    /**
     * 새 옵션의 재고 행을 수량 0 으로 만든다.
     *
     * @param skuId   방금 만든 옵션 ID
     * @param actorId 옵션을 만든 사용자 ID
     */
    public void openStock(long skuId, long actorId) {
        inventoryMapper.insertInitial(skuId, actorId);
    }

    /**
     * 옵션들의 재고가 모두 0 인지 확인한다. 재고 행을 옵션 ID 오름차순으로 잠근 뒤(FOR UPDATE) 판단하므로,
     * 확인과 삭제 사이에 입고가 끼어들지 못한다 (입고도 같은 재고 행을 잠근다 — {@link #record}).
     *
     * @param skuIds 삭제하려는 옵션 ID들 (비어 있으면 확인할 것이 없다)
     * @throws BusinessException 409 {@code PRODUCT_HAS_STOCK} — 재고가 남은 옵션이 있음 (옵션 코드·수량을 문구에 담는다)
     */
    public void ensureNoStock(List<Long> skuIds) {
        if (skuIds.isEmpty()) {
            return;
        }
        List<InventoryStock> remaining = inventoryMapper.lockBySkuIds(skuIds).stream()
                .filter(stock -> stock.quantity() > 0)
                .toList();
        if (remaining.isEmpty()) {
            return;
        }
        String listed = remaining.stream()
                .limit(MAX_LISTED_SKUS)
                .map(stock -> stock.skuCode() + " " + stock.quantity() + "개")
                .collect(Collectors.joining(", "));
        String more = remaining.size() > MAX_LISTED_SKUS ? " 외 " + (remaining.size() - MAX_LISTED_SKUS) + "개 옵션" : "";
        throw new BusinessException(ErrorCode.PRODUCT_HAS_STOCK,
                "재고가 남아 있어 삭제할 수 없습니다 (" + listed + more + "). 재고 조정으로 0 개를 만든 뒤 삭제해 주세요.");
    }

    /**
     * 입고 또는 재고 조정을 등록한다 (T05-02).
     *
     * <ol>
     *   <li>유형별 조합 규칙 (400): 판매 유형 금지, 조정은 사유 필수, 입고에 사유 금지, 조정에 매입처 금지</li>
     *   <li>조정은 관리자만 (403) — 컨트롤러가 먼저 막고, 여기서 한 번 더 (이중 방어)</li>
     *   <li>재고 행 잠금 → <b>다음 문장으로</b> 옵션·상품 삭제 여부 확인 (404 {@code PRODUCT_SKU_NOT_FOUND}).
     *       판매중지 옵션도 입고·조정할 수 있다</li>
     *   <li>새 수량 = 현재고 ± 수량. 0 보다 작으면 409 {@code INSUFFICIENT_STOCK} (재고·이력 그대로)</li>
     *   <li>현재고 변경(입고면 최근 입고 일시도) + 이력 1건 (출처 MANUAL)</li>
     * </ol>
     *
     * @param actorId 처리자 ID
     * @param admin   처리자가 관리자인가
     * @param request 형식 검증을 마친 요청
     * @return 이력 ID·변동 후 재고
     */
    public InventoryTransactionResponse record(long actorId, boolean admin, InventoryTransactionRequest request) {
        InventoryTxnType type = request.txnType();
        checkCombination(request);
        if (type.isAdjustment() && !admin) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "재고 조정은 관리자만 할 수 있습니다.");
        }

        long skuId = request.skuId();
        int current = inventoryMapper.lockQuantity(skuId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_SKU_NOT_FOUND));
        if (!inventoryMapper.isActiveSku(skuId)) {
            throw new BusinessException(ErrorCode.PRODUCT_SKU_NOT_FOUND);
        }
        int quantity = request.quantity();
        int after = type.increases() ? current + quantity : current - quantity;
        if (after < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK,
                    "현재고(" + current + "개)보다 많이 줄일 수 없습니다. 재고를 확인해 주세요.");
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        inventoryMapper.updateQuantity(skuId, after, type == InventoryTxnType.INBOUND, now, actorId);
        InventoryTransactionInsertParam txn = new InventoryTransactionInsertParam(skuId, type, quantity, after,
                InventoryRefType.MANUAL, null, request.reasonCode(), blankToNull(request.supplierName()),
                blankToNull(request.memo()), now, actorId);
        transactionMapper.insert(txn);
        recordAudit(actorId, request, current, after, txn.getTxnId());

        log.info("재고 {}: skuId={}, txnId={}, quantity={}, after={}, reason={}, by={}",
                type, skuId, txn.getTxnId(), quantity, after, request.reasonCode(), actorId);
        return new InventoryTransactionResponse(txn.getTxnId(), skuId, type, quantity, after);
    }

    /** 입고 → {@code CREATE}, 조정 → {@code ADJUST} 한 줄 (재고 이력과 같은 트랜잭션) */
    private void recordAudit(long actorId, InventoryTransactionRequest request, int before, int after, Long txnId) {
        InventoryTxnType type = request.txnType();
        // 옵션 식별 정보 — 이미 잠근 재고 행의 옵션이라 그대로 읽힌다
        InventoryResponse sku = inventoryMapper.findBySkuId(request.skuId()).orElse(null);
        AuditChanges detail = AuditChanges.create()
                .target("skuCode", sku == null ? null : sku.skuCode())
                .target("productName", sku == null ? null : sku.productName())
                .target("optionName", sku == null ? null : sku.optionName())
                .change("quantity", before, after)
                .value("txnType", type)
                .value("changeQuantity", request.quantity())
                .value("reasonCode", request.reasonCode())
                .value("supplierName", blankToNull(request.supplierName()))
                .value("txnId", txnId);
        if (blankToNull(request.memo()) != null) {
            detail.value("hasMemo", true); // 자유 입력이라 내용은 남기지 않는다
        }
        auditLogger.record(actorId, type.isAdjustment() ? AuditAction.ADJUST : AuditAction.CREATE,
                AuditTargetType.INVENTORY, request.skuId(), detail);
    }

    /**
     * 판매 확정의 재고 차감 (T06-03 — F-SAL-04). 호출하는 판매 확정 트랜잭션에 참여한다.
     *
     * <ol>
     *   <li>재고 행을 옵션 ID 오름차순으로 한 번에 잠근다 ({@code lockBySkuIds}) — 같은 옵션을 함께 파는 확정끼리 교착하지 않는다</li>
     *   <li>부족한 줄(현재고 &lt; 수량)을 <b>모두</b> 모아 409 {@code INSUFFICIENT_STOCK} — 아직 아무것도 바꾸지 않았으므로 재고·이력 그대로</li>
     *   <li>줄마다 현재고 차감 + 이력 {@code SALE_OUT} (출처 SALES_ORDER, 메모 = 판매번호)</li>
     * </ol>
     *
     * <p>삭제된 옵션은 따로 보지 않는다 — 옵션은 재고가 0 일 때만 삭제되므로(F-PRD-06) 삭제된 옵션은 언제나 부족으로 걸린다.</p>
     *
     * @param orderId 판매 ID (이력의 ref_id)
     * @param orderNo 판매번호 (이력 메모)
     * @param lines   줄일 옵션·수량 — 같은 옵션은 한 줄 (판매 품목 유일 제약)
     * @throws BusinessException 409 {@code INSUFFICIENT_STOCK} — {@code errors[]} 에 줄마다 "재고 부족 — 이름: 요청 n개, 현재 m개"
     */
    public void saleOut(long orderId, String orderNo, List<StockChangeLine> lines, long actorId) {
        Map<Long, Integer> stock = lockStock(lines);
        List<FieldErrorDetail> shortages = lines.stream()
                .filter(line -> stock.getOrDefault(line.skuId(), 0) < line.quantity())
                .map(line -> new FieldErrorDetail(line.errorField(), "재고 부족 — " + line.label() + ": 요청 "
                        + line.quantity() + "개, 현재 " + stock.getOrDefault(line.skuId(), 0) + "개"))
                .toList();
        if (!shortages.isEmpty()) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK,
                    "재고가 부족한 품목이 있어 확정할 수 없습니다. 수량을 줄이거나 입고한 뒤 다시 확정해 주세요.", shortages);
        }
        apply(orderId, orderNo, lines, InventoryTxnType.SALE_OUT, stock, actorId);
    }

    /**
     * 판매 취소의 재고 복원 (T06-03 — F-SAL-05). 확정 때와 같은 순서로 잠그고 수량을 되돌린다 + 이력 {@code SALE_CANCEL_IN}.
     * 그사이 옵션이 삭제됐어도(재고 0 일 때만 가능) 재고 행은 남아 있어 복원된다 — 실물이 돌아오는 것이므로 그대로 둔다.
     */
    public void saleCancelIn(long orderId, String orderNo, List<StockChangeLine> lines, long actorId) {
        apply(orderId, orderNo, lines, InventoryTxnType.SALE_CANCEL_IN, lockStock(lines), actorId);
    }

    /** 재고 행들을 옵션 ID 오름차순으로 잠그고 옵션별 현재고를 돌려준다 (재고 행이 없는 옵션은 빠진다 — 0 으로 본다) */
    private Map<Long, Integer> lockStock(List<StockChangeLine> lines) {
        List<Long> skuIds = lines.stream().map(StockChangeLine::skuId).distinct().sorted().toList();
        return inventoryMapper.lockBySkuIds(skuIds).stream()
                .collect(Collectors.toMap(InventoryStock::skuId, InventoryStock::quantity));
    }

    /** 잠근 재고에 판매 변동을 반영한다 — 옵션 ID 순으로 현재고 변경 + 이력 */
    private void apply(long orderId, String orderNo, List<StockChangeLine> lines, InventoryTxnType type,
                       Map<Long, Integer> stock, long actorId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        for (StockChangeLine line : lines.stream().sorted(Comparator.comparingLong(StockChangeLine::skuId)).toList()) {
            int current = stock.getOrDefault(line.skuId(), 0);
            int after = type.increases() ? current + line.quantity() : current - line.quantity();
            inventoryMapper.updateQuantity(line.skuId(), after, false, now, actorId);
            transactionMapper.insert(new InventoryTransactionInsertParam(line.skuId(), type, line.quantity(), after,
                    InventoryRefType.SALES_ORDER, orderId, null, null, orderNo, now, actorId));
        }
        log.info("재고 {}: orderId={}, orderNo={}, lines={}, by={}", type, orderId, orderNo, lines.size(), actorId);
    }

    /** 유형별 조합 규칙 — 어긋나면 항목별 사유를 모아 400 */
    private static void checkCombination(InventoryTransactionRequest request) {
        InventoryTxnType type = request.txnType();
        List<FieldErrorDetail> errors = new ArrayList<>();
        if (!type.isManual()) {
            errors.add(new FieldErrorDetail("txnType", "판매 출고·판매 취소는 판매 기능에서만 생깁니다. 입고 또는 조정을 선택해 주세요."));
        } else if (type.isAdjustment()) {
            if (request.reasonCode() == null) {
                errors.add(new FieldErrorDetail("reasonCode", "조정 사유를 선택해 주세요."));
            }
            if (blankToNull(request.supplierName()) != null) {
                errors.add(new FieldErrorDetail("supplierName", "매입처명은 입고에만 입력할 수 있습니다."));
            }
        } else if (request.reasonCode() != null) {
            errors.add(new FieldErrorDetail("reasonCode", "입고에는 조정 사유를 넣지 않습니다. 필요하면 메모에 적어 주세요."));
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null, errors);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
