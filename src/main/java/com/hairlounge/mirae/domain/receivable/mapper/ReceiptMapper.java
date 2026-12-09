package com.hairlounge.mirae.domain.receivable.mapper;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptSortColumn;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptResponse;
import com.hairlounge.mirae.global.common.Sort;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 수금(receipt) SQL — T09-01 (명세: docs/tables/receipt.md, 설계: docs/menus/M08-receivable.md). XML: mapper/receivable/ReceiptMapper.xml
 *
 * <p>삭제된(is_deleted) 수금은 조회·합계·존재 확인에서 모두 빠진다.</p>
 */
@Mapper
public interface ReceiptMapper {

    /** 수금을 등록한다. 등록 후 {@code param.getReceiptId()} 에 생성된 ID 가 채워진다 */
    int insert(ReceiptInsertParam param);

    /** 검색 조건에 맞는 수금 한 페이지 (거래처 코드·상호·등록자 이름 포함) */
    List<ReceiptResponse> search(@Param("cond") ReceiptSearchCondition condition,
                                 @Param("sort") Sort<ReceiptSortColumn> sort,
                                 @Param("limit") int limit, @Param("offset") long offset);

    /** 검색 조건에 맞는 수금 수 */
    long count(@Param("cond") ReceiptSearchCondition condition);

    /** 검색 조건 전체의 수금 합계 (없으면 0) */
    BigDecimal sumAmount(@Param("cond") ReceiptSearchCondition condition);

    /** 삭제되지 않은 수금 한 건. 없거나 삭제됐으면 빈 Optional */
    Optional<ReceiptResponse> findById(long receiptId);

    /**
     * 논리 삭제. 이미 삭제된 수금은 바꾸지 않는다.
     *
     * @return 바뀐 행 수 (0 이면 없거나 이미 삭제됨 — 동시에 두 번 지운 경우 포함)
     */
    int softDelete(@Param("receiptId") long receiptId, @Param("now") OffsetDateTime now, @Param("deletedBy") long deletedBy);

    /** 이 거래처에 삭제되지 않은 수금이 한 건이라도 있는가 (거래처 삭제 전 확인) */
    boolean existsByCustomer(long customerId);
}
