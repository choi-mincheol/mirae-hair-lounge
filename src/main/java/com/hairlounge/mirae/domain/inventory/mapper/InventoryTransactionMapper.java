package com.hairlounge.mirae.domain.inventory.mapper;

import com.hairlounge.mirae.domain.inventory.dto.InventoryHistoryResponse;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 재고 변동 이력(inventory_transaction) Mapper. SQL: resources/mapper/inventory/InventoryTransactionMapper.xml
 * (T05-02 등록, T05-03 조회 — 명세: docs/tables/inventory_transaction.md)
 *
 * <p>이력은 등록·조회만 한다 — 앱 계정에는 수정·삭제 권한이 없다 (V5).</p>
 */
@Mapper
public interface InventoryTransactionMapper {

    /** 이력 1건 등록 → {@code param.txnId} 가 채워진다 */
    int insert(InventoryTransactionInsertParam param);

    /** 이력 한 페이지 — 최신순 고정 (발생 일시 내림차순, 같으면 이력 ID 내림차순). 삭제된 옵션의 이력 포함 */
    List<InventoryHistoryResponse> search(@Param("cond") InventoryTransactionSearchCondition cond,
                                          @Param("limit") int limit, @Param("offset") long offset);

    /** 조건에 맞는 이력 수 */
    long count(@Param("cond") InventoryTransactionSearchCondition cond);

    /** 이력 한 건 */
    Optional<InventoryHistoryResponse> findById(long txnId);
}
