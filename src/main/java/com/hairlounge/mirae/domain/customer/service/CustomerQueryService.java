package com.hairlounge.mirae.domain.customer.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerSortColumn;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerResponse;
import com.hairlounge.mirae.domain.customer.dto.CustomerSaleInfo;
import com.hairlounge.mirae.domain.customer.dto.CustomerStatementInfo;
import com.hairlounge.mirae.domain.customer.dto.CustomerSummaryResponse;
import com.hairlounge.mirae.domain.customer.mapper.CustomerMapper;
import com.hairlounge.mirae.domain.customer.mapper.CustomerRow;
import com.hairlounge.mirae.domain.customer.mapper.CustomerSearchCondition;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.util.Masking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * 거래처 목록·상세 조회. (T04-01 — F-CUS-02·03, 설계: docs/menus/M04-customer.md)
 *
 * <p><b>개인정보 마스킹 (ISMS P-2)</b>: 목록은 대표자명·휴대폰 모두 마스킹, 상세는 휴대폰만 마스킹.
 * 휴대폰 원문은 상세에서 {@code unmask=true} 로 요청할 때만 주고, <b>누가 언제 어느 거래처의 원문을 봤는지 기록</b>한다.
 * 감사 로그 테이블(audit_log)은 T08-01 에서 생기므로 그때까지는 애플리케이션 로그에 남긴다 (번호 자체는 남기지 않는다,
 * 2026-12-03 사용자 결정). 원문 조회 권한: 로그인 사용자 누구나 (직원이 거래처에 연락해야 하므로).</p>
 */
@Service
@Transactional(readOnly = true)
public class CustomerQueryService {

    private static final Logger log = LoggerFactory.getLogger(CustomerQueryService.class);

    /** 기본 정렬: 거래처 코드 오름차순 (= 등록 순) */
    static final Sort<CustomerSortColumn> DEFAULT_SORT = new Sort<>(CustomerSortColumn.CUSTOMER_CODE, SortDirection.ASC);

    private final CustomerMapper customerMapper;

    public CustomerQueryService(CustomerMapper customerMapper) {
        this.customerMapper = customerMapper;
    }

    /**
     * 거래처를 검색한다 (삭제된 거래처 제외, 개인정보 마스킹).
     *
     * @param keyword 상호·대표자명·거래처 코드 부분 일치 (null·공백이면 조건 없음)
     * @param region  영업 지역 정확히 일치 (앞뒤 공백 제거, 비었으면 조건 없음)
     * @param sort    {@code customerCode|salonName|createdAt[,asc|desc]} — 허용 외 400
     */
    public PageResponse<CustomerSummaryResponse> search(String keyword, String region, CustomerStatus status,
                                                        PageRequest page, String sort) {
        Sort<CustomerSortColumn> order = Sort.parse(sort, CustomerSortColumn.class, DEFAULT_SORT);
        String regionValue = region == null || region.isBlank() ? null : region.trim();
        CustomerSearchCondition condition = new CustomerSearchCondition(LikePattern.escape(keyword), regionValue, status);

        long total = customerMapper.count(condition);
        List<CustomerSummaryResponse> content = total == 0 ? List.of()
                : customerMapper.search(condition, order, page.size(), page.offset()).stream()
                .map(CustomerSummaryResponse::of)
                .toList();
        return PageResponse.of(content, page, total);
    }

    /**
     * 거래처 상세.
     *
     * @param actorId 조회하는 사용자 ID (원문 조회 기록용)
     * @param unmask  true 면 대표자 휴대폰 원문 — 조회 사실을 기록한다
     * @throws BusinessException 404 {@code CUSTOMER_NOT_FOUND} — 없거나 삭제된 거래처
     */
    public CustomerResponse detail(long actorId, long customerId, boolean unmask) {
        CustomerRow row = customerMapper.findById(customerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
        if (unmask && row.ownerPhone() != null) {
            // TODO(T08-01): audit_log 테이블에 기록 (지금은 애플리케이션 로그 — 번호 원문은 남기지 않는다)
            log.info("거래처 연락처 원문 조회: customerId={}, code={}, by={}", customerId, row.customerCode(), actorId);
        }
        return CustomerResponse.of(row, unmask);
    }

    /**
     * 판매 등록용 거래처 정보 (T06-01 — 판매 도메인이 거래처 Mapper 를 직접 쓰지 않도록 여기서 제공).
     * 개인정보는 넘기지 않는다. 비활성 여부 판단은 판매 서비스가 한다.
     *
     * @return 삭제되지 않은 거래처면 정보, 없거나 삭제됐으면 빈 Optional
     */
    public Optional<CustomerSaleInfo> findForSale(long customerId) {
        return customerMapper.findById(customerId)
                .map(row -> new CustomerSaleInfo(row.customerId(), row.customerCode(), row.salonName(), row.status()));
    }

    /**
     * 거래명세서 "공급받는자" 칸 정보 (T06-05 — 판매 도메인이 거래처 Mapper 를 직접 쓰지 않도록 여기서 제공).
     *
     * <p>대표자명 원문을 인쇄하므로 <b>누가 어느 판매의 명세서로 어느 거래처 정보를 봤는지 기록</b>한다 (원문은 기록하지 않는다).
     * 감사 로그(audit_log)는 T08-01 — 그때까지 애플리케이션 로그.</p>
     *
     * @param actorId    명세서를 연 사용자 ID
     * @param customerId 판매의 거래처 ID
     * @param orderNo    판매번호 (기록용)
     * @return 삭제되지 않은 거래처면 정보, 없거나 삭제됐으면 빈 Optional (판매 이력이 있으면 삭제가 막혀 보통은 있다)
     */
    public Optional<CustomerStatementInfo> findForStatement(long actorId, long customerId, String orderNo) {
        Optional<CustomerStatementInfo> info = customerMapper.findById(customerId).map(row -> new CustomerStatementInfo(
                row.customerCode(), row.salonName(), Masking.formatBusinessNo(row.businessNo()), row.ownerName(),
                joinAddress(row.address(), row.addressDetail()), Masking.formatPhone(row.salonTel())));
        if (info.isPresent()) {
            // TODO(T08-01): audit_log 테이블에 기록 (지금은 애플리케이션 로그 — 대표자명 원문은 남기지 않는다)
            log.info("거래명세서 거래처 정보 조회: customerId={}, code={}, orderNo={}, by={}",
                    customerId, info.get().customerCode(), orderNo, actorId);
        }
        return info;
    }

    /** "기본 주소 상세 주소" (둘 다 없으면 null) */
    private static String joinAddress(String address, String detail) {
        String joined = ((address == null ? "" : address.strip()) + " " + (detail == null ? "" : detail.strip())).strip();
        return joined.isEmpty() ? null : joined;
    }
}
