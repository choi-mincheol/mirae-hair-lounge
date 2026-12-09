package com.hairlounge.mirae.domain.receivable.service;

import com.hairlounge.mirae.domain.customer.dto.CustomerSaleInfo;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptCreateRequest;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptResponse;
import com.hairlounge.mirae.domain.receivable.mapper.ReceiptInsertParam;
import com.hairlounge.mirae.domain.receivable.mapper.ReceiptMapper;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 수금 등록·삭제. (T09-01 — F-RCV-02·04, 설계: docs/menus/M08-receivable.md 2·4장)
 *
 * <p><b>등록</b> (로그인 사용자 누구나)</p>
 * <ul>
 *   <li>수금일은 1년 전 ~ 오늘 (미래 날짜 불가 — 받지 않은 돈을 미리 적지 않게, 2026-12-09 사용자 결정 3)</li>
 *   <li>삭제된 거래처는 404. <b>거래중지 거래처도 받을 수 있다</b> — 거래를 끊은 미용실의 외상도 받아야 하므로 (결정 4)</li>
 *   <li>미수금보다 많이 받아도 된다 (선수금, 결정 2). 판매 건과 맞추지 않는다 (거래처 단위 잔액)</li>
 * </ul>
 *
 * <p><b>삭제</b> (관리자, 잘못 입력한 수금 정정): 논리 삭제. 수정 기능은 없다 — 삭제 후 다시 등록한다 (결정 7). 사유는 받지 않는다 (결정 8).</p>
 *
 * <p><b>감사 로그</b> (규칙: docs/menus/M09-system.md 1.1): 등록 {@code CREATE}·삭제 {@code DELETE} 를 업무와 같은 트랜잭션으로
 * {@code RECEIPT} 에 남긴다 — 대상은 거래처 코드·상호, 상세는 수금일·금액·방법, 메모는 있음만 (자유 입력 원문 금지).
 * 애플리케이션 로그도 남긴다.</p>
 */
@Service
@Transactional
public class ReceiptCommandService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptCommandService.class);

    /** 수금일 허용 범위 — 과거 1년 (판매일과 같은 1년), 미래 불가 */
    static final int RECEIPT_DATE_PAST_YEARS = 1;

    private final ReceiptMapper receiptMapper;
    private final ReceiptQueryService queryService;
    private final CustomerQueryService customerQueryService;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public ReceiptCommandService(ReceiptMapper receiptMapper, ReceiptQueryService queryService,
                                 CustomerQueryService customerQueryService, AuditLogger auditLogger, Clock clock) {
        this.receiptMapper = receiptMapper;
        this.queryService = queryService;
        this.customerQueryService = customerQueryService;
        this.auditLogger = auditLogger;
        this.clock = clock;
    }

    /**
     * 수금을 등록한다.
     *
     * @return 등록된 수금 (거래처 코드·상호·등록자 이름 포함)
     * @throws BusinessException 400 {@code INVALID_INPUT} 수금일 범위 밖 / 404 {@code CUSTOMER_NOT_FOUND} 없거나 삭제된 거래처
     */
    public ReceiptResponse create(long actorId, ReceiptCreateRequest request) {
        checkReceiptDate(request.receiptDate());
        // 거래처 정보는 거래처 도메인 서비스로 (다른 도메인 Mapper 를 직접 쓰지 않는다). 상태는 묻지 않는다 (거래중지도 가능)
        CustomerSaleInfo customer = customerQueryService.findForSale(request.customerId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
        String memo = blankToNull(request.memo());

        ReceiptInsertParam param = new ReceiptInsertParam(customer.customerId(), request.receiptDate(), request.amount(),
                request.method(), memo, OffsetDateTime.now(clock), actorId);
        receiptMapper.insert(param);
        long receiptId = param.getReceiptId();

        auditLogger.record(actorId, AuditAction.CREATE, AuditTargetType.RECEIPT, receiptId,
                details(customer.customerCode(), customer.salonName(), request.receiptDate(), request.amount(), request.method(),
                        memo != null));
        log.info("수금 등록: receiptId={}, customerId={}, amount={}, method={}, by={}",
                receiptId, customer.customerId(), request.amount(), request.method(), actorId);
        return queryService.detail(receiptId);
    }

    /**
     * 수금을 논리 삭제한다 (관리자 — 잘못 입력한 수금 정정).
     *
     * @throws BusinessException 404 {@code RECEIPT_NOT_FOUND} 없거나 이미 삭제됨 (동시에 두 번 지운 경우 포함)
     */
    public void delete(long actorId, long receiptId) {
        ReceiptResponse target = queryService.detail(receiptId);
        if (receiptMapper.softDelete(receiptId, OffsetDateTime.now(clock), actorId) == 0) {
            throw new BusinessException(ErrorCode.RECEIPT_NOT_FOUND);
        }
        auditLogger.record(actorId, AuditAction.DELETE, AuditTargetType.RECEIPT, receiptId,
                details(target.customerCode(), target.salonName(), target.receiptDate(), target.amount(), target.method(),
                        target.memo() != null));
        log.info("수금 삭제: receiptId={}, customerId={}, amount={}, by={}", receiptId, target.customerId(), target.amount(), actorId);
    }

    // ===== 도우미 =====

    /** 1년 전 ~ 오늘 (한국 날짜) */
    private void checkReceiptDate(LocalDate receiptDate) {
        LocalDate today = BusinessTime.today(clock);
        if (receiptDate.isBefore(today.minusYears(RECEIPT_DATE_PAST_YEARS)) || receiptDate.isAfter(today)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("receiptDate", "수금일은 1년 전부터 오늘까지 입력할 수 있습니다.")));
        }
    }

    /** 감사 로그 상세 — 대상(거래처 코드·상호) + 수금일·금액·방법, 메모는 있을 때만 hasMemo=true */
    private static AuditChanges details(String customerCode, String salonName, LocalDate receiptDate, BigDecimal amount,
                                        ReceiptMethod method, boolean hasMemo) {
        return AuditChanges.create().target("customerCode", customerCode).target("salonName", salonName)
                .value("receiptDate", receiptDate).value("amount", amount).value("method", method)
                .value("hasMemo", hasMemo ? true : null);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
