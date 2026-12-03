package com.hairlounge.mirae.domain.customer.mapper;

import com.hairlounge.mirae.domain.customer.domain.CustomerSortColumn;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.global.common.Sort;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 거래처(customer) SQL. (T04-01, 명세: docs/tables/customer.md, XML: mapper/customer/CustomerMapper.xml)
 *
 * <p>조회는 모두 <b>삭제되지 않은 거래처만</b> 본다.</p>
 */
@Mapper
public interface CustomerMapper {

    /** 검색 조건에 맞는 거래처 한 페이지 */
    List<CustomerRow> search(@Param("cond") CustomerSearchCondition condition, @Param("sort") Sort<CustomerSortColumn> sort,
                             @Param("limit") int limit, @Param("offset") long offset);

    /** 검색 조건에 맞는 거래처 수 */
    long count(@Param("cond") CustomerSearchCondition condition);

    /** 삭제되지 않은 거래처 하나. 없거나 삭제됐으면 빈 Optional. */
    Optional<CustomerRow> findById(long customerId);

    /**
     * 삭제되지 않은 거래처 중 이 사업자번호(숫자 10자리)를 쓰는 거래처가 있는가.
     *
     * @param excludeCustomerId 이 거래처는 빼고 본다 (수정 시 자기 자신) — 등록이면 null
     */
    boolean existsByBusinessNo(@Param("businessNo") String businessNo, @Param("excludeCustomerId") Long excludeCustomerId);

    /**
     * 거래처 코드 번호 채번 — 시퀀스 {@code customer_code_seq} 의 다음 값.
     * 같은 트랜잭션에서 여러 번 부를 수 있어 XML 에서 1차 캐시를 끈다 (S-043).
     */
    long nextCodeSeq();

    /**
     * 거래처를 등록한다. 등록 후 {@code param.getCustomerId()} 에 생성된 ID 가 채워진다.
     *
     * @throws org.springframework.dao.DuplicateKeyException 사업자번호(삭제되지 않은 거래처끼리)·코드가 이미 있을 때 (동시 등록)
     */
    int insert(CustomerInsertParam param);

    /**
     * 거래처 정보 전체 수정 (T04-02) — 코드·상태·삭제 정보는 바꾸지 않는다.
     *
     * @return 바뀐 행 수 — 0 이면 없거나 삭제된 거래처
     * @throws org.springframework.dao.DuplicateKeyException 다른 거래처가 같은 사업자번호를 먼저 쓴 경우 (동시 요청)
     */
    int update(@Param("customerId") long customerId, @Param("v") CustomerValues values,
               @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /**
     * 거래 상태 변경 (T04-02, 관리자).
     *
     * @return 바뀐 행 수 — 0 이면 없거나 삭제된 거래처
     */
    int updateStatus(@Param("customerId") long customerId, @Param("status") CustomerStatus status,
                     @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /**
     * 논리 삭제 (T04-02, 관리자) — 코드는 남아 다시 쓰이지 않고, 사업자번호는 다른 거래처가 다시 쓸 수 있게 된다 (부분 유일 인덱스).
     *
     * @return 바뀐 행 수 — 0 이면 없거나 이미 삭제된 거래처
     */
    int softDelete(@Param("customerId") long customerId, @Param("now") OffsetDateTime now, @Param("deletedBy") long deletedBy);
}
