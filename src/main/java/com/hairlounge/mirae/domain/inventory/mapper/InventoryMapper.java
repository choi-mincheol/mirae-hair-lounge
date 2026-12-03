package com.hairlounge.mirae.domain.inventory.mapper;

import com.hairlounge.mirae.domain.inventory.domain.InventorySortColumn;
import com.hairlounge.mirae.domain.inventory.dto.InventoryResponse;
import com.hairlounge.mirae.global.common.Sort;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 현재고(inventory) Mapper. SQL: resources/mapper/inventory/InventoryMapper.xml (T05-01, 명세: docs/tables/inventory.md)
 *
 * <p>조회는 삭제되지 않은 상품·옵션의 재고만. 재고 수량을 바꾸는 SQL 은 이력과 함께 T05-02 에서 추가한다.</p>
 */
@Mapper
public interface InventoryMapper {

    /**
     * 옵션의 재고 행을 수량 0 으로 만든다 — 옵션을 만드는 트랜잭션 안에서 호출한다.
     *
     * @return 1 (이미 있으면 PK 위반 예외)
     */
    int insertInitial(@Param("skuId") long skuId, @Param("updatedBy") long updatedBy);

    /** 재고 현황 한 페이지 (옵션 단위) */
    List<InventoryResponse> search(@Param("cond") InventorySearchCondition cond, @Param("sort") Sort<InventorySortColumn> sort,
                                   @Param("limit") int limit, @Param("offset") long offset);

    /** 검색 조건에 맞는 옵션 수 */
    long count(@Param("cond") InventorySearchCondition cond);

    /** 옵션 하나의 재고. 옵션·상품이 없거나 삭제됐으면 빈 Optional */
    Optional<InventoryResponse> findBySkuId(long skuId);

    /**
     * 재고 행들을 옵션 ID 오름차순으로 잠그고 수량을 읽는다 ({@code SELECT … FOR UPDATE}).
     * 오름차순으로 잠가 여러 옵션을 동시에 다루는 요청끼리 교착(deadlock)하지 않게 한다.
     *
     * @param skuIds 비어 있지 않은 옵션 ID 목록
     */
    List<InventoryStock> lockBySkuIds(@Param("skuIds") List<Long> skuIds);
}
