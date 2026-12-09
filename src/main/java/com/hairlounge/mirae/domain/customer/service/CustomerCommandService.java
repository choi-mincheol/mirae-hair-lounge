package com.hairlounge.mirae.domain.customer.service;

import com.hairlounge.mirae.domain.customer.dto.CustomerCreateRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerInput;
import com.hairlounge.mirae.domain.customer.dto.CustomerResponse;
import com.hairlounge.mirae.domain.customer.dto.CustomerStatusRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerUpdateRequest;
import com.hairlounge.mirae.domain.customer.mapper.CustomerInsertParam;
import com.hairlounge.mirae.domain.customer.mapper.CustomerMapper;
import com.hairlounge.mirae.domain.customer.mapper.CustomerRow;
import com.hairlounge.mirae.domain.customer.mapper.CustomerValues;
import com.hairlounge.mirae.domain.receivable.service.ReceiptQueryService;
import com.hairlounge.mirae.domain.sales.service.SalesOrderQueryService;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.util.Masking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * 거래처 등록·수정·상태 변경·삭제. (T04-01 — F-CUS-01 등록, T04-02 — F-CUS-03·04 수정·비활성·삭제, 설계: docs/menus/M04-customer.md 2장)
 *
 * <p><b>입력 정리 규칙</b> (등록·수정 공통 — {@link CustomerInput})</p>
 * <ul>
 *   <li>상호만 필수. 앞뒤 공백을 지우고, 빈 값은 null 로 저장한다</li>
 *   <li>휴대폰·매장 전화·사업자번호·우편번호는 <b>숫자만</b> 저장한다 (입력의 하이픈·공백 제거 — 형식은 요청 검증에서 확인)</li>
 *   <li>삭제되지 않은 <b>다른</b> 거래처와 사업자번호가 같으면 409 {@code BUSINESS_NO_DUPLICATED}
 *       (먼저 확인하고, 확인과 저장 사이의 동시 요청은 DB 부분 유일 인덱스가 막는다)</li>
 * </ul>
 *
 * <p><b>등록</b>: 거래처 코드는 자동 채번 {@code C-0001} — 시퀀스라 동시 등록에도 겹치지 않는다. 직접 입력은 받지 않는다.</p>
 *
 * <p><b>수정·상태 변경·삭제</b> (T04-02)</p>
 * <ul>
 *   <li>수정은 전체 수정(PUT) — 코드·상태는 바꾸지 않는다. 로그인 사용자 누구나</li>
 *   <li>상태 변경(비활성/활성)·삭제는 관리자. 없거나 삭제된 거래처는 404 {@code CUSTOMER_NOT_FOUND}</li>
 *   <li>삭제는 논리 삭제 — 코드는 남아 다시 쓰이지 않고, 사업자번호는 다른 거래처가 다시 쓸 수 있다.
 *       판매 이력(임시 저장·취소 포함)이 있으면 삭제 불가 409 {@code CUSTOMER_HAS_ORDERS} — 비활성을 권한다 (T06-02).
 *       수금 기록(삭제되지 않은 것)이 있어도 409 {@code CUSTOMER_HAS_RECEIPTS} (T09-01)</li>
 * </ul>
 *
 * <p><b>감사 로그</b> (T08-01b, 규칙: docs/menus/M09-system.md 1.1): 등록·수정·상태 변경·삭제를 업무와 같은 트랜잭션으로
 * {@code CUSTOMER} 에 남긴다 — 대상은 코드·상호. 수정은 바뀐 항목만 전·후: <b>대표자명·휴대폰은 마스킹</b>(원문으로 비교),
 * 매장 전화·사업자번호·주소는 사업장 정보라 그대로(하이픈 표시), 메모는 바뀌었음만 (2026-12-08 결정 3).
 * 바뀐 것이 없으면 기록하지 않는다. 애플리케이션 로그(개인정보 없음)도 그대로 남긴다.</p>
 */
@Service
@Transactional
public class CustomerCommandService {

    private static final Logger log = LoggerFactory.getLogger(CustomerCommandService.class);

    /** 사업자번호 부분 유일 인덱스 (V4) — 동시 요청 충돌이 사업자번호 때문인지 구분한다 */
    static final String BUSINESS_NO_UNIQUE_INDEX = "uk_customer_business_no";

    /** 거래처 코드 접두어 */
    static final String CODE_PREFIX = "C-";

    private final CustomerMapper customerMapper;
    private final CustomerQueryService queryService;
    private final SalesOrderQueryService salesOrderQueryService;
    private final ReceiptQueryService receiptQueryService;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public CustomerCommandService(CustomerMapper customerMapper, CustomerQueryService queryService,
                                  SalesOrderQueryService salesOrderQueryService, ReceiptQueryService receiptQueryService,
                                  AuditLogger auditLogger, Clock clock) {
        this.customerMapper = customerMapper;
        this.queryService = queryService;
        this.salesOrderQueryService = salesOrderQueryService;
        this.receiptQueryService = receiptQueryService;
        this.auditLogger = auditLogger;
        this.clock = clock;
    }

    /**
     * 거래처를 등록한다.
     *
     * @param actorId 등록하는 사용자 ID
     * @return 등록된 거래처 상세 (대표자 휴대폰은 마스킹)
     * @throws BusinessException 409 {@code BUSINESS_NO_DUPLICATED} 사업자번호 중복
     */
    public CustomerResponse create(long actorId, CustomerCreateRequest request) {
        CustomerValues v = normalize(request);
        checkBusinessNoFree(v.businessNo(), null);

        CustomerInsertParam param = new CustomerInsertParam(nextCode(), v.salonName(), v.ownerName(), v.ownerPhone(),
                v.salonTel(), v.businessNo(), v.zipCode(), v.address(), v.addressDetail(), v.region(), v.memo(), actorId);
        try {
            customerMapper.insert(param);
        } catch (DuplicateKeyException e) {
            throw duplicate(e);
        }
        auditLogger.record(actorId, AuditAction.CREATE, AuditTargetType.CUSTOMER, param.getCustomerId(),
                identify(param.getCustomerCode(), v.salonName())
                        .value("businessNo", Masking.formatBusinessNo(v.businessNo()))
                        .value("region", v.region()));
        log.info("거래처 등록: customerId={}, code={}, by={}", param.getCustomerId(), param.getCustomerCode(), actorId);
        return queryService.detail(actorId, param.getCustomerId(), false);
    }

    // ===== 수정 · 상태 변경 · 삭제 (T04-02) =====

    /**
     * 거래처 정보를 전체 수정한다 (코드·상태 제외).
     *
     * @return 수정된 거래처 상세 (대표자 휴대폰은 마스킹)
     * @throws BusinessException 404 {@code CUSTOMER_NOT_FOUND} / 409 {@code BUSINESS_NO_DUPLICATED}
     */
    public CustomerResponse update(long actorId, long customerId, CustomerUpdateRequest request) {
        // 없는 거래처가 다른 거래처의 사업자번호로 409 를 받지 않도록 존재부터 확인한다
        CustomerRow before = findCustomer(customerId);
        CustomerValues v = normalize(request);
        checkBusinessNoFree(v.businessNo(), customerId);
        int changed;
        try {
            changed = customerMapper.update(customerId, v, now(), actorId);
        } catch (DuplicateKeyException e) {
            throw duplicate(e);
        }
        if (changed == 0) {
            // 확인과 수정 사이에 삭제된 경우
            throw new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND);
        }
        // 바뀐 항목만 전·후 — 개인정보는 원문으로 비교하고 마스킹한 값으로 남긴다. 아무것도 바뀌지 않았으면 기록하지 않는다
        AuditChanges changes = identify(before.customerCode(), before.salonName())
                .change("salonName", before.salonName(), v.salonName())
                .changeMasked("ownerName", before.ownerName(), v.ownerName(), Masking::name)
                .changeMasked("ownerPhone", before.ownerPhone(), v.ownerPhone(), Masking::phone)
                .change("salonTel", Masking.formatPhone(before.salonTel()), Masking.formatPhone(v.salonTel()))
                .change("businessNo", Masking.formatBusinessNo(before.businessNo()), Masking.formatBusinessNo(v.businessNo()))
                .change("zipCode", before.zipCode(), v.zipCode())
                .change("address", before.address(), v.address())
                .change("addressDetail", before.addressDetail(), v.addressDetail())
                .change("region", before.region(), v.region())
                .changeHidden("memo", before.memo(), v.memo());
        if (changes.hasChanges()) {
            auditLogger.record(actorId, AuditAction.UPDATE, AuditTargetType.CUSTOMER, customerId, changes);
        }
        log.info("거래처 수정: customerId={}, by={}", customerId, actorId);
        return queryService.detail(actorId, customerId, false);
    }

    /**
     * 거래 상태를 바꾼다 (비활성 ↔ 거래중, 관리자).
     *
     * @return 바뀐 거래처 상세
     * @throws BusinessException 404 {@code CUSTOMER_NOT_FOUND}
     */
    public CustomerResponse changeStatus(long actorId, long customerId, CustomerStatusRequest request) {
        CustomerRow before = findCustomer(customerId);
        if (customerMapper.updateStatus(customerId, request.status(), now(), actorId) == 0) {
            throw new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND);
        }
        if (before.status() != request.status()) {
            auditLogger.record(actorId, AuditAction.UPDATE, AuditTargetType.CUSTOMER, customerId,
                    identify(before.customerCode(), before.salonName()).change("status", before.status(), request.status()));
        }
        log.info("거래처 상태 변경: customerId={}, status={}, by={}", customerId, request.status(), actorId);
        return queryService.detail(actorId, customerId, false);
    }

    /**
     * 거래처를 논리 삭제한다 (관리자).
     *
     * @throws BusinessException 404 {@code CUSTOMER_NOT_FOUND} / 409 {@code CUSTOMER_HAS_ORDERS} 판매 이력 있음
     *                           / 409 {@code CUSTOMER_HAS_RECEIPTS} 수금 기록 있음 (T09-01)
     */
    public void delete(long actorId, long customerId) {
        // 판매 이력이 있는 거래처는 지우지 않는다 — 판매·명세서가 거래처를 가리키므로 비활성으로 거래만 멈춘다 (T06-02)
        // 판매 테이블은 판매 도메인 서비스로 확인한다 (다른 도메인 Mapper 를 직접 쓰지 않는다)
        if (salesOrderQueryService.existsByCustomer(customerId)) {
            throw new BusinessException(ErrorCode.CUSTOMER_HAS_ORDERS);
        }
        // 수금 기록이 있는 거래처도 지우지 않는다 — 미수금 계산이 거래처를 가리킨다 (T09-01, 수금 도메인 서비스로 확인)
        if (receiptQueryService.existsByCustomer(customerId)) {
            throw new BusinessException(ErrorCode.CUSTOMER_HAS_RECEIPTS);
        }
        CustomerRow target = findCustomer(customerId);
        if (customerMapper.softDelete(customerId, now(), actorId) == 0) {
            throw new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND);
        }
        auditLogger.record(actorId, AuditAction.DELETE, AuditTargetType.CUSTOMER, customerId,
                identify(target.customerCode(), target.salonName()));
        log.info("거래처 삭제: customerId={}, by={}", customerId, actorId);
    }

    // ===== 도우미 =====

    /** 없거나 삭제된 거래처는 404 */
    private CustomerRow findCustomer(long customerId) {
        return customerMapper.findById(customerId).orElseThrow(() -> new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
    }

    /** 감사 로그 대상 식별 정보 — 거래처 코드·상호 (판매 기록과 같은 이름) */
    private static AuditChanges identify(String customerCode, String salonName) {
        return AuditChanges.create().target("customerCode", customerCode).target("salonName", salonName);
    }

    /** 요청을 저장 형식으로 정리한다 — 공백 제거·빈 값 null·번호는 숫자만 */
    private static CustomerValues normalize(CustomerInput in) {
        return new CustomerValues(in.salonName().trim(), blankToNull(in.ownerName()), digitsOrNull(in.ownerPhone()),
                digitsOrNull(in.salonTel()), digitsOrNull(in.businessNo()), blankToNull(in.zipCode()),
                blankToNull(in.address()), blankToNull(in.addressDetail()), blankToNull(in.region()),
                blankToNull(in.memo()));
    }

    /**
     * 사업자번호를 다른(삭제되지 않은) 거래처가 쓰고 있으면 409.
     *
     * @param excludeCustomerId 수정 중인 자기 자신 (등록이면 null)
     */
    private void checkBusinessNoFree(String businessNo, Long excludeCustomerId) {
        if (businessNo != null && customerMapper.existsByBusinessNo(businessNo, excludeCustomerId)) {
            throw new BusinessException(ErrorCode.BUSINESS_NO_DUPLICATED);
        }
    }

    /**
     * 확인 뒤 동시 요청으로 유일 제약에 걸린 경우. 이미 실패한 트랜잭션에서는 다시 조회할 수 없어 제약 이름으로 구분한다 (S-011).
     * 코드 충돌은 시퀀스라 생기지 않으므로 그 밖의 경우는 공통 409.
     */
    private static BusinessException duplicate(DuplicateKeyException e) {
        String message = e.getMostSpecificCause().getMessage();
        boolean businessNo = message != null && message.contains(BUSINESS_NO_UNIQUE_INDEX);
        return new BusinessException(businessNo ? ErrorCode.BUSINESS_NO_DUPLICATED : ErrorCode.DUPLICATE_RESOURCE);
    }

    /** 다음 거래처 코드 — {@code C-} + 4자리 이상 숫자 (1 → C-0001, 12345 → C-12345) */
    private String nextCode() {
        return CODE_PREFIX + String.format("%04d", customerMapper.nextCodeSeq());
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

    /** 숫자만 남긴다 (하이픈·공백 제거). 비었으면 null */
    private static String digitsOrNull(String value) {
        if (value == null) {
            return null;
        }
        String digits = value.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? null : digits;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
