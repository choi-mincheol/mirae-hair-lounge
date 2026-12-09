package com.hairlounge.mirae.domain.receivable.service;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;
import com.hairlounge.mirae.domain.receivable.domain.ReceiptSortColumn;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptPageResponse;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptResponse;
import com.hairlounge.mirae.domain.receivable.mapper.ReceiptMapper;
import com.hairlounge.mirae.domain.receivable.mapper.ReceiptSearchCondition;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * 수금 내역·한 건 조회. (T09-01 — F-RCV-03, 설계: docs/menus/M08-receivable.md 4장)
 *
 * <p>목록은 공통 페이지 응답에 조건 전체의 수금 합계를 더해 돌려준다 (판매 목록과 같은 방식).
 * 수금일은 DATE(한국 날짜)라 시간대 변환 없이 그대로 비교한다. 기본 기간(이번 달)은 화면이 정해 보낸다.
 * 삭제된 수금은 나오지 않는다.</p>
 */
@Service
@Transactional(readOnly = true)
public class ReceiptQueryService {

    /** 기본 정렬: 수금일 최신순 (같은 날은 최근 등록 먼저) */
    static final Sort<ReceiptSortColumn> DEFAULT_SORT = new Sort<>(ReceiptSortColumn.RECEIPT_DATE, SortDirection.DESC);

    private final ReceiptMapper receiptMapper;

    public ReceiptQueryService(ReceiptMapper receiptMapper) {
        this.receiptMapper = receiptMapper;
    }

    /**
     * 수금 내역을 검색한다.
     *
     * @param keyword    상호·거래처 코드 부분 일치 (공백뿐이면 무시)
     * @param customerId 거래처 하나만
     * @param method     수금 방법 하나만
     * @param from       수금일 시작 (포함, 없으면 처음부터)
     * @param to         수금일 끝 (포함, 없으면 끝까지)
     * @param sort       {@code receiptDate|amount[,asc|desc]} — 허용 외 400, 기본 수금일 내림차순
     * @throws BusinessException 400 {@code INVALID_INPUT} — 시작일이 종료일보다 늦음 / 기간 1년 초과 (둘 다 줬을 때)
     */
    public ReceiptPageResponse search(String keyword, Long customerId, ReceiptMethod method, LocalDate from, LocalDate to,
                                      PageRequest page, String sort) {
        checkPeriod(from, to);
        Sort<ReceiptSortColumn> order = Sort.parse(sort, ReceiptSortColumn.class, DEFAULT_SORT);
        ReceiptSearchCondition condition = new ReceiptSearchCondition(LikePattern.escape(keyword), customerId, method, from, to);

        long total = receiptMapper.count(condition);
        List<ReceiptResponse> content = total == 0 ? List.of()
                : receiptMapper.search(condition, order, page.size(), page.offset());
        return ReceiptPageResponse.of(PageResponse.of(content, page, total), receiptMapper.sumAmount(condition));
    }

    /**
     * 수금 한 건 (등록 응답의 Location 대상).
     *
     * @throws BusinessException 404 {@code RECEIPT_NOT_FOUND} — 없거나 삭제됨
     */
    public ReceiptResponse detail(long receiptId) {
        return receiptMapper.findById(receiptId).orElseThrow(() -> new BusinessException(ErrorCode.RECEIPT_NOT_FOUND));
    }

    /**
     * 이 거래처에 삭제되지 않은 수금이 한 건이라도 있는가 (거래처 삭제 전 확인, 거래처 서비스가 호출).
     * 삭제된 수금은 오입력이라 이력으로 보지 않는다.
     */
    public boolean existsByCustomer(long customerId) {
        return receiptMapper.existsByCustomer(customerId);
    }

    /** 시작일 ≤ 종료일, 기간 최대 1년 (판매 목록·재고 이력과 같은 규칙) */
    static void checkPeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            return;
        }
        if (from.isAfter(to)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("from", "시작일은 종료일보다 늦을 수 없습니다.")));
        }
        if (to.isAfter(from.plusYears(1))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("to", "조회 기간은 최대 1년입니다.")));
        }
    }
}
