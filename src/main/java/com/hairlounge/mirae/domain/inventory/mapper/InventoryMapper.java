package com.hairlounge.mirae.domain.inventory.mapper;

import com.hairlounge.mirae.domain.inventory.domain.InventorySortColumn;
import com.hairlounge.mirae.domain.inventory.dto.InventoryResponse;
import com.hairlounge.mirae.domain.inventory.dto.InventoryValuationResponse;
import com.hairlounge.mirae.global.common.Sort;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 현재고(inventory) Mapper. SQL: resources/mapper/inventory/InventoryMapper.xml (T05-01, 명세: docs/tables/inventory.md)
 *
 * <p>조회는 삭제되지 않은 상품·옵션의 재고만. 수량 변경(T05-02)은 {@link #lockQuantity} 로 잠근 뒤
 * {@link #isActiveSku} 로 삭제 여부를 따로 확인하고 {@link #updateQuantity} 한다 — 이력 등록과 같은 트랜잭션.</p>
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

    /** 재고 금액 (T05-04, 관리자) — 삭제되지 않은 옵션의 현재고 × 매입가 합계, 재고 있는 옵션 수 */
    InventoryValuationResponse valuation();

    /**
     * 재고 행들을 옵션 ID 오름차순으로 잠그고 수량을 읽는다 ({@code SELECT … FOR UPDATE}).
     * 오름차순으로 잠가 여러 옵션을 동시에 다루는 요청끼리 교착(deadlock)하지 않게 한다.
     *
     * @param skuIds 비어 있지 않은 옵션 ID 목록
     */
    List<InventoryStock> lockBySkuIds(@Param("skuIds") List<Long> skuIds);

    /**
     * 옵션 하나의 재고 행을 잠그고({@code FOR UPDATE}) 현재고를 읽는다 (T05-02). 재고 행이 없으면 빈 Optional.
     *
     * <p>삭제 여부는 여기서 보지 않는다 — 잠금을 기다린 뒤에도 같은 문장 안에서는 조인한 옵션·상품 행이 옛 상태로 보일 수 있어서,
     * 잠근 <b>다음 문장</b>({@link #isActiveSku})으로 확인한다 (READ COMMITTED 는 문장마다 새로 읽는다).</p>
     */
    Optional<Integer> lockQuantity(long skuId);

    /** 옵션과 그 상품이 둘 다 삭제되지 않았는가 (T05-02) */
    boolean isActiveSku(long skuId);

    /**
     * 현재고를 바꾼다 (T05-02). 입고면 최근 입고 일시도 함께.
     *
     * @return 바뀐 행 수 (잠근 행이라 1)
     */
    int updateQuantity(@Param("skuId") long skuId, @Param("quantity") int quantity, @Param("inbound") boolean inbound,
                       @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);
}
