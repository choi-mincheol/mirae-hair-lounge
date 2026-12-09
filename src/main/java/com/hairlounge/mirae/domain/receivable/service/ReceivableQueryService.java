package com.hairlounge.mirae.domain.receivable.service;

import com.hairlounge.mirae.domain.receivable.domain.ReceivableSortColumn;
import com.hairlounge.mirae.domain.receivable.dto.ReceivablePageResponse;
import com.hairlounge.mirae.domain.receivable.dto.ReceivableResponse;
import com.hairlounge.mirae.domain.receivable.mapper.ReceivableMapper;
import com.hairlounge.mirae.domain.receivable.mapper.ReceivableSearchCondition;
import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * 거래처별 미수금 현황. (T09-01 — F-RCV-01, 설계: docs/menus/M08-receivable.md 2·3장)
 *
 * <p><b>계산</b>: 잔액 = 기준일까지의 확정 판매 합계 - 기준일까지의 수금 합계 (거래처 단위, 판매 건과 1:1 매칭하지 않음).
 * 0 보다 크면 미수금, 작으면 선수금(미리 받은 돈 — 미수금보다 많이 받는 것을 허용, 2026-12-09 사용자 결정 2).
 * 취소 판매·삭제 수금은 기준일과 상관없이 뺀다 (결정 5 — 단순화).</p>
 *
 * <p><b>목록</b>: 판매나 수금이 한 번이라도 있는 거래처 (결정 6). 기본은 잔액이 0 이 아닌 거래처만, 미수금 큰 순.
 * 판매 금액을 보는 화면이라 권한은 판매 목록과 같이 로그인 사용자 누구나.</p>
 */
@Service
@Transactional(readOnly = true)
public class ReceivableQueryService {

    /** 기본 정렬: 미수금 큰 순 */
    static final Sort<ReceivableSortColumn> DEFAULT_SORT = new Sort<>(ReceivableSortColumn.OUTSTANDING, SortDirection.DESC);

    private final ReceivableMapper receivableMapper;
    private final Clock clock;

    public ReceivableQueryService(ReceivableMapper receivableMapper, Clock clock) {
        this.receivableMapper = receivableMapper;
        this.clock = clock;
    }

    /**
     * 미수금 현황을 검색한다.
     *
     * @param asOf            기준일 (없으면 오늘 — 한국 날짜)
     * @param keyword         상호·거래처 코드 부분 일치 (공백뿐이면 무시)
     * @param onlyOutstanding true 면 잔액(미수금·선수금)이 있는 거래처만
     * @param sort            {@code outstanding|salesTotal|lastReceiptDate|salonName[,asc|desc]} — 허용 외 400, 기본 미수금 큰 순
     * @return 한 페이지 + 실제 기준일 + 조건 전체 합계
     */
    public ReceivablePageResponse search(LocalDate asOf, String keyword, boolean onlyOutstanding, PageRequest page, String sort) {
        LocalDate baseDate = asOf != null ? asOf : BusinessTime.today(clock);
        Sort<ReceivableSortColumn> order = Sort.parse(sort, ReceivableSortColumn.class, DEFAULT_SORT);
        ReceivableSearchCondition condition = new ReceivableSearchCondition(baseDate, LikePattern.escape(keyword), onlyOutstanding);

        long total = receivableMapper.count(condition);
        List<ReceivableResponse> content = total == 0 ? List.of()
                : receivableMapper.search(condition, order, page.size(), page.offset());
        return ReceivablePageResponse.of(PageResponse.of(content, page, total), baseDate, receivableMapper.totals(condition));
    }
}
