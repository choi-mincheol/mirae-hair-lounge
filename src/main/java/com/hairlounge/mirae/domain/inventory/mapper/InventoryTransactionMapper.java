package com.hairlounge.mirae.domain.inventory.mapper;

import org.apache.ibatis.annotations.Mapper;

/**
 * 재고 변동 이력(inventory_transaction) Mapper. SQL: resources/mapper/inventory/InventoryTransactionMapper.xml
 * (T05-02, 명세: docs/tables/inventory_transaction.md)
 *
 * <p>이력은 등록·조회만 한다 — 앱 계정에는 수정·삭제 권한이 없다 (V5). 조회는 T05-03 에서 추가한다.</p>
 */
@Mapper
public interface InventoryTransactionMapper {

    /** 이력 1건 등록 → {@code param.txnId} 가 채워진다 */
    int insert(InventoryTransactionInsertParam param);
}
