package com.hairlounge.mirae.domain.inventory.service;

import com.hairlounge.mirae.domain.inventory.domain.InventoryRefType;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionRequest;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionResponse;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryMapper;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryStock;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionInsertParam;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionMapper;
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
import java.util.List;
import java.util.stream.Collectors;

/**
 * 재고 변경 (설계: docs/menus/M06-inventory.md 1장, docs/tables/inventory.md).
 *
 * <ul>
 *   <li>{@link #openStock} (T05-01): 옵션을 만들 때 재고 행(0개)을 같은 트랜잭션에서 만든다 — "옵션마다 재고 행 1개"</li>
 *   <li>{@link #ensureNoStock} (T05-01): 상품·옵션 삭제 전에 재고 행을 잠그고 재고가 0 인지 확인한다 (F-PRD-06)</li>
 *   <li>{@link #record} (T05-02): 입고·조정 등록 — 재고 행 잠금 → 옵션 삭제 여부 → 새 수량 검증 → 현재고 변경 + 이력 1건 (F-INV-02·03)</li>
 * </ul>
 *
 * <p>모든 재고 변경은 같은 재고 행을 {@code FOR UPDATE} 로 잠그므로, 입고·조정·삭제 확인(·판매 확정 T06)이 동시에 와도 한 줄로 처리된다.
 * 호출하는 쪽의 트랜잭션에 참여한다 (기본 전파 REQUIRED).</p>
 *
 * <p>감사 로그는 T08-01 에서 연결한다 — 지금은 애플리케이션 로그에 누가 무엇을 했는지 남긴다.</p>
 */
@Service
@Transactional
public class InventoryCommandService {

    private static final Logger log = LoggerFactory.getLogger(InventoryCommandService.class);

    /** 오류 문구에 나열할 옵션 수 상한 (옵션이 많은 상품) */
    private static final int MAX_LISTED_SKUS = 5;

    private final InventoryMapper inventoryMapper;
    private final InventoryTransactionMapper transactionMapper;
    private final Clock clock;

    public InventoryCommandService(InventoryMapper inventoryMapper, InventoryTransactionMapper transactionMapper, Clock clock) {
        this.inventoryMapper = inventoryMapper;
        this.transactionMapper = transactionMapper;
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

        log.info("재고 {}: skuId={}, txnId={}, quantity={}, after={}, reason={}, by={}",
                type, skuId, txn.getTxnId(), quantity, after, request.reasonCode(), actorId);
        return new InventoryTransactionResponse(txn.getTxnId(), skuId, type, quantity, after);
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
