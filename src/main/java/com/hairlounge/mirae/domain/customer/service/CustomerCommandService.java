package com.hairlounge.mirae.domain.customer.service;

import com.hairlounge.mirae.domain.customer.dto.CustomerCreateRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerResponse;
import com.hairlounge.mirae.domain.customer.mapper.CustomerInsertParam;
import com.hairlounge.mirae.domain.customer.mapper.CustomerMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 거래처 등록 (로그인 사용자). (T04-01 — F-CUS-01, 설계: docs/menus/M04-customer.md 2장)
 *
 * <p><b>등록 규칙</b></p>
 * <ul>
 *   <li>상호만 필수. 앞뒤 공백을 지우고, 빈 값은 null 로 저장한다</li>
 *   <li>휴대폰·매장 전화·사업자번호·우편번호는 <b>숫자만</b> 저장한다 (입력의 하이픈·공백 제거 — 형식은 요청 검증에서 확인)</li>
 *   <li>거래처 코드는 자동 채번 {@code C-0001} — 시퀀스라 동시 등록에도 겹치지 않는다. 직접 입력은 받지 않는다</li>
 *   <li>삭제되지 않은 다른 거래처와 사업자번호가 같으면 409 {@code BUSINESS_NO_DUPLICATED}
 *       (먼저 확인하고, 확인과 등록 사이의 동시 등록은 DB 부분 유일 인덱스가 막는다)</li>
 * </ul>
 *
 * <p>감사 로그는 T08-01 에서 연결한다 — 지금은 애플리케이션 로그에 누가 무엇을 했는지 남긴다 (개인정보 없이).</p>
 */
@Service
@Transactional
public class CustomerCommandService {

    private static final Logger log = LoggerFactory.getLogger(CustomerCommandService.class);

    /** 사업자번호 부분 유일 인덱스 (V4) — 동시 등록 충돌이 사업자번호 때문인지 구분한다 */
    static final String BUSINESS_NO_UNIQUE_INDEX = "uk_customer_business_no";

    /** 거래처 코드 접두어 */
    static final String CODE_PREFIX = "C-";

    private final CustomerMapper customerMapper;
    private final CustomerQueryService queryService;

    public CustomerCommandService(CustomerMapper customerMapper, CustomerQueryService queryService) {
        this.customerMapper = customerMapper;
        this.queryService = queryService;
    }

    /**
     * 거래처를 등록한다.
     *
     * @param actorId 등록하는 사용자 ID
     * @return 등록된 거래처 상세 (대표자 휴대폰은 마스킹)
     * @throws BusinessException 409 {@code BUSINESS_NO_DUPLICATED} 사업자번호 중복
     */
    public CustomerResponse create(long actorId, CustomerCreateRequest request) {
        String businessNo = digitsOrNull(request.businessNo());
        if (businessNo != null && customerMapper.existsByBusinessNo(businessNo)) {
            throw new BusinessException(ErrorCode.BUSINESS_NO_DUPLICATED);
        }

        CustomerInsertParam param = new CustomerInsertParam(nextCode(), request.salonName().trim(),
                blankToNull(request.ownerName()), digitsOrNull(request.ownerPhone()), digitsOrNull(request.salonTel()),
                businessNo, blankToNull(request.zipCode()), blankToNull(request.address()),
                blankToNull(request.addressDetail()), blankToNull(request.region()), blankToNull(request.memo()), actorId);
        try {
            customerMapper.insert(param);
        } catch (DuplicateKeyException e) {
            // 위의 확인과 등록 사이에 같은 사업자번호가 먼저 등록된 경우 (동시 요청).
            // 이미 실패한 트랜잭션에서는 다시 조회할 수 없어 제약 이름으로 구분한다 (S-011). 코드 충돌은 시퀀스라 생기지 않는다
            throw new BusinessException(violates(e, BUSINESS_NO_UNIQUE_INDEX)
                    ? ErrorCode.BUSINESS_NO_DUPLICATED : ErrorCode.DUPLICATE_RESOURCE);
        }
        log.info("거래처 등록: customerId={}, code={}, by={}", param.getCustomerId(), param.getCustomerCode(), actorId);
        return queryService.detail(actorId, param.getCustomerId(), false);
    }

    /** 다음 거래처 코드 — {@code C-} + 4자리 이상 숫자 (1 → C-0001, 12345 → C-12345) */
    private String nextCode() {
        return CODE_PREFIX + String.format("%04d", customerMapper.nextCodeSeq());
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

    /** DB 오류 메시지에 이 제약 이름이 있는가 (PostgreSQL 은 위반한 제약 이름을 메시지에 담는다) */
    private static boolean violates(DuplicateKeyException e, String constraintName) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.contains(constraintName);
    }
}
