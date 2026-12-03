package com.hairlounge.mirae.domain.customer.mapper;

import com.hairlounge.mirae.domain.customer.domain.CustomerSortColumn;
import com.hairlounge.mirae.global.common.Sort;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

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

    /** 삭제되지 않은 거래처 중 이 사업자번호(숫자 10자리)를 쓰는 거래처가 있는가 */
    boolean existsByBusinessNo(String businessNo);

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
}
