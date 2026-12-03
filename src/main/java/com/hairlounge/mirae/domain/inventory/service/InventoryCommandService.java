package com.hairlounge.mirae.domain.inventory.service;

import com.hairlounge.mirae.domain.inventory.mapper.InventoryMapper;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryStock;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 재고 변경 (T05-01 — 설계: docs/menus/M06-inventory.md 1장, docs/tables/inventory.md).
 *
 * <p>지금은 다른 기능(상품)이 부르는 두 가지만 있다. 입고·조정 등록은 T05-02, 판매 출고·취소는 T06 에서 붙인다.</p>
 * <ul>
 *   <li>{@link #openStock}: 옵션을 만들 때 재고 행(0개)을 같은 트랜잭션에서 만든다 — "옵션마다 재고 행 1개"</li>
 *   <li>{@link #ensureNoStock}: 상품·옵션 삭제 전에 재고 행을 잠그고 재고가 0 인지 확인한다 (F-PRD-06)</li>
 * </ul>
 *
 * <p>호출하는 쪽의 트랜잭션에 참여한다 (기본 전파 REQUIRED) — 옵션 생성·삭제와 함께 커밋·롤백된다.</p>
 */
@Service
@Transactional
public class InventoryCommandService {

    /** 오류 문구에 나열할 옵션 수 상한 (옵션이 많은 상품) */
    private static final int MAX_LISTED_SKUS = 5;

    private final InventoryMapper inventoryMapper;

    public InventoryCommandService(InventoryMapper inventoryMapper) {
        this.inventoryMapper = inventoryMapper;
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
     * 확인과 삭제 사이에 입고가 끼어들지 못한다 (입고도 같은 재고 행을 잠근다 — T05-02).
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
}
