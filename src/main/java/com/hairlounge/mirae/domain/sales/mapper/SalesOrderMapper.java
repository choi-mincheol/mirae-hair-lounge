package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderSortColumn;
import com.hairlounge.mirae.domain.sales.dto.LastSalePriceResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderSummaryResponse;
import com.hairlounge.mirae.global.common.Sort;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 판매·판매 품목 SQL. (T06-01 등록, T06-02 조회·수정·삭제, T06-03 확정·취소 — 명세: docs/tables/sales_order.md·sales_order_item.md,
 * XML: mapper/sales/SalesOrderMapper.xml)
 */
@Mapper
public interface SalesOrderMapper {

    // ===== 등록 (T06-01) =====

    /**
     * 판매를 등록한다 (상태 DRAFT). 등록 후 {@code param.getOrderId()} 에 생성된 ID 가 채워진다.
     *
     * @throws org.springframework.dao.DuplicateKeyException 판매번호가 겹칠 때 (채번이 원자적이라 정상 흐름에서는 없음)
     */
    int insert(SalesOrderInsertParam param);

    /**
     * 판매 품목을 한 문장으로 등록한다.
     *
     * @param items 비어 있으면 안 된다 (판매 품목은 1개 이상)
     */
    int insertItems(@Param("orderId") long orderId, @Param("items") List<SalesOrderItemValues> items);

    // ===== 조회 (T06-02) =====

    /** 검색 조건에 맞는 판매 한 페이지 (품목 수·등록자 이름 포함) */
    List<SalesOrderSummaryResponse> search(@Param("cond") SalesOrderSearchCondition condition,
                                           @Param("sort") Sort<SalesOrderSortColumn> sort,
                                           @Param("limit") int limit, @Param("offset") long offset);

    /**
     * 판매 목록 CSV 줄 (T09-04) — 목록과 같은 조건·같은 정렬로 최대 {@code limit} 줄.
     * 부르는 쪽은 한도 + 1 을 넘겨 한도 초과를 알아낸다.
     */
    List<SalesOrderExportRow> exportRows(@Param("cond") SalesOrderSearchCondition condition,
                                         @Param("sort") Sort<SalesOrderSortColumn> sort, @Param("limit") int limit);

    /** 검색 조건에 맞는 판매 수 */
    long count(@Param("cond") SalesOrderSearchCondition condition);

    /** 검색 조건 전체의 확정·임시 저장 합계 (없으면 0) */
    SalesOrderTotals totals(@Param("cond") SalesOrderSearchCondition condition);

    /** 판매 머리 정보 + 처리자 이름. 없으면 빈 Optional */
    Optional<SalesOrderDetailRow> findDetail(long orderId);

    /** 판매 품목 — 행 번호 순 */
    List<SalesOrderItemResponse> findItems(long orderId);

    /** 이 거래처의 판매가 한 건이라도 있는가 (상태 무관 — 거래처 삭제 전 확인) */
    boolean existsByCustomer(long customerId);

    /**
     * 이 거래처에 옵션별로 마지막으로 판 단가 (T09-07). 확정된 판매만 — 임시 저장·취소 제외.
     * 같은 날 판매가 여럿이면 늦게 확정된 것. 판매 기록이 없는 옵션은 결과에 없다. 옵션 ID 순.
     *
     * @param skuIds 비어 있으면 안 된다 (서비스가 1~100개로 검사)
     */
    List<LastSalePriceResponse> findLastPrices(@Param("customerId") long customerId, @Param("skuIds") Collection<Long> skuIds);

    // ===== 수정 · 삭제 (T06-02) · 확정 · 취소 (T06-03) =====

    /**
     * 판매 행을 잠그고(FOR UPDATE) 상태·거래처·등록자를 읽는다 — 상태 확인과 변경 사이에 다른 요청(동시 수정·확정·취소)이 끼지 못하게 한다.
     * 수정·삭제·확정·취소는 모두 이것으로 판매 행을 <b>먼저</b> 잠근다 (확정·취소는 그다음 재고 행 — 잠금 순서 고정으로 교착 방지).
     * 같은 트랜잭션에서 다시 부를 수 있어 XML 에서 1차 캐시를 끈다 (S-043).
     *
     * @return 없으면 빈 Optional
     */
    Optional<SalesOrderLockRow> lockById(long orderId);

    /** 판매 머리 정보 수정 (판매번호·상태는 그대로) — 잠근 뒤 DRAFT 인 것을 확인하고 부른다 */
    int updateHeader(@Param("orderId") long orderId, @Param("customerId") long customerId,
                     @Param("orderDate") LocalDate orderDate, @Param("totalAmount") BigDecimal totalAmount,
                     @Param("supplyAmount") BigDecimal supplyAmount, @Param("vatAmount") BigDecimal vatAmount,
                     @Param("memo") String memo, @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /** 판매의 품목을 모두 지운다 (수정 = 품목 전체 교체) */
    int deleteItems(long orderId);

    /**
     * 임시 저장(DRAFT) 판매를 물리 삭제한다 — 품목은 FK CASCADE 로 함께 지워진다.
     *
     * @return 지운 행 수 — DRAFT 가 아니면 0 (조건에 상태 포함, 이중 방어)
     */
    int deleteDraft(long orderId);

    /**
     * 임시 저장 → 확정 (확정 일시·확정자). 잠근 뒤 DRAFT 인 것을 확인하고 부른다.
     *
     * @return 바뀐 행 수 — DRAFT 가 아니면 0 (조건에 상태 포함, 이중 방어)
     */
    int confirm(@Param("orderId") long orderId, @Param("now") OffsetDateTime now, @Param("actorId") long actorId);

    /**
     * 확정 → 취소 (취소 일시·취소자·사유). 잠근 뒤 CONFIRMED 인 것을 확인하고 부른다.
     *
     * @return 바뀐 행 수 — CONFIRMED 가 아니면 0
     */
    int cancel(@Param("orderId") long orderId, @Param("reason") String reason, @Param("now") OffsetDateTime now,
               @Param("actorId") long actorId);
}
