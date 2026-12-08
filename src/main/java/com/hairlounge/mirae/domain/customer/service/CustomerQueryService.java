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
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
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
 * 휴대폰 원문은 상세에서 {@code unmask=true} 로 요청할 때만 주고, <b>누가 언제 어느 거래처의 원문을 봤는지 기록</b>한다
 * — 감사 로그 {@code VIEW_PERSONAL_INFO} (T08-01). 조회는 읽기 전용 트랜잭션이라 <b>별도 트랜잭션</b>으로 기록하고,
 * 기록이 실패하면 예외가 올라가 원문을 돌려주지 않는다 (기록 없는 열람 방지). 번호 원문은 기록하지 않는다 (2026-12-03 사용자 결정).
 * 원문 조회 권한: 로그인 사용자 누구나 (직원이 거래처에 연락해야 하므로).</p>
 */
@Service
@Transactional(readOnly = true)
public class CustomerQueryService {

    private static final Logger log = LoggerFactory.getLogger(CustomerQueryService.class);

    /** 기본 정렬: 거래처 코드 오름차순 (= 등록 순) */
    static final Sort<CustomerSortColumn> DEFAULT_SORT = new Sort<>(CustomerSortColumn.CUSTOMER_CODE, SortDirection.ASC);

    private final CustomerMapper customerMapper;
    private final AuditLogger auditLogger;

    public CustomerQueryService(CustomerMapper customerMapper, AuditLogger auditLogger) {
        this.customerMapper = customerMapper;
        this.auditLogger = auditLogger;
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
     * @param unmask  true 면 대표자 휴대폰 원문 — 조회 사실을 감사 로그에 남긴다 (실패하면 예외, 원문 없음)
     * @throws BusinessException 404 {@code CUSTOMER_NOT_FOUND} — 없거나 삭제된 거래처
     */
    public CustomerResponse detail(long actorId, long customerId, boolean unmask) {
        CustomerRow row = customerMapper.findById(customerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
        if (unmask && row.ownerPhone() != null) {
            // 원문을 돌려주기 전에 기록한다 — 기록이 실패하면 예외로 끝나 원문이 나가지 않는다. 번호 원문은 남기지 않는다
            auditLogger.recordSeparately(actorId, AuditAction.VIEW_PERSONAL_INFO, AuditTargetType.CUSTOMER, customerId,
                    AuditChanges.create().target("customerCode", row.customerCode()).target("salonName", row.salonName())
                            .value("fields", List.of("ownerPhone")).value("purpose", "거래처 상세 연락처"));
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
     * <p>대표자명 원문을 인쇄하므로 <b>누가 어느 판매의 명세서로 어느 거래처 정보를 봤는지</b> 감사 로그
     * {@code VIEW_PERSONAL_INFO} 로 남긴다 (별도 트랜잭션, 원문은 기록하지 않음 — T08-01). 기록이 실패하면 예외 — 명세서가 나가지 않는다.</p>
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
            auditLogger.recordSeparately(actorId, AuditAction.VIEW_PERSONAL_INFO, AuditTargetType.CUSTOMER, customerId,
                    AuditChanges.create().target("customerCode", info.get().customerCode())
                            .target("salonName", info.get().salonName())
                            .value("fields", List.of("ownerName")).value("purpose", "거래명세서").value("orderNo", orderNo));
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
