package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.dto.LoginHistoryResponse;
import com.hairlounge.mirae.domain.auth.dto.RepeatedLoginFailureResponse;
import com.hairlounge.mirae.domain.auth.mapper.LoginHistoryMapper;
import com.hairlounge.mirae.domain.auth.mapper.LoginHistoryRow;
import com.hairlounge.mirae.domain.auth.mapper.LoginHistorySearchCondition;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.SearchPeriod;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.util.Masking;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;

import static com.hairlounge.mirae.global.util.Texts.blankToNull;

/**
 * 접속기록 조회 (관리자 전용 — 컨트롤러 {@code @PreAuthorize} + URL 규칙). T08-02b — F-SYS-03·ISMS L-5, 설계: docs/menus/M09-system.md 1.3
 *
 * <p><b>기간</b> (2026-12-08 사용자 결정): 둘 다 비우면 <b>최근 30일</b>(월 1회 점검), 한쪽만 400, 시작일 &gt; 종료일 400,
 * 최대 3개월 초과 400. 날짜는 한국 시간 → [시작일 00:00, 종료일 다음 날 00:00).</p>
 *
 * <p><b>아이디 가리기</b>: 등록된 계정이 아닌 시도(user_id 없음)의 아이디는 비밀번호를 잘못 넣은 값일 수 있어
 * {@link Masking#loginId} 로 가린다. 등록된 계정은 원문 (점검하려면 누구 계정인지 알아야 함).</p>
 *
 * <p><b>반복 실패</b>: 기간 안 로그인 실패가 잠금 기준({@code mirae.auth.max-failed-attempts}) 이상인 아이디 — 최대 20개.
 * 조회 자체는 기록하지 않는다 (2026-12-08 결정 7).</p>
 */
@Service
@Transactional(readOnly = true)
public class LoginHistoryQueryService {

    /** 기간을 비웠을 때 보여 줄 날 수 (오늘 포함) */
    static final int DEFAULT_DAYS = 30;
    /** 한 번에 조회할 수 있는 최대 기간 (3개월 — 공통 {@link SearchPeriod}) */
    static final Period MAX_PERIOD = Period.ofMonths(3);
    /** 반복 실패 계정 최대 표시 수 */
    static final int REPEATED_LIMIT = 20;

    private final LoginHistoryMapper mapper;
    private final AuthProperties authProperties;
    private final Clock clock;

    public LoginHistoryQueryService(LoginHistoryMapper mapper, AuthProperties authProperties, Clock clock) {
        this.mapper = mapper;
        this.authProperties = authProperties;
        this.clock = clock;
    }

    /**
     * 접속기록 목록 — 최신순.
     *
     * @param loginId   입력된 아이디 (앞뒤 공백 제거 후 정확히 일치, 공백뿐이면 조건 없음)
     * @param eventType 이벤트 (없으면 전체)
     * @param clientIp  접속 IP (앞뒤 공백 제거 후 정확히 일치)
     * @throws BusinessException 400 {@code INVALID_INPUT} — 한쪽 날짜만 / 시작일이 종료일보다 늦음 / 3개월 초과
     */
    public PageResponse<LoginHistoryResponse> search(LocalDate from, LocalDate to, String loginId, LoginEventType eventType,
                                                     String clientIp, PageRequest page) {
        SearchPeriod period = period(from, to);
        LoginHistorySearchCondition condition = new LoginHistorySearchCondition(period.startInclusive(), period.endExclusive(),
                blankToNull(loginId), eventType, blankToNull(clientIp));

        long total = mapper.count(condition);
        List<LoginHistoryResponse> content = total == 0 ? List.of()
                : mapper.search(condition, page.size(), page.offset()).stream().map(LoginHistoryQueryService::toResponse).toList();
        return PageResponse.of(content, page, total);
    }

    /**
     * 반복 실패 계정 — 기간 안 실패 횟수가 잠금 기준 이상인 아이디 (실패 많은 순, 최대 {@value #REPEATED_LIMIT}개).
     *
     * @throws BusinessException 400 {@code INVALID_INPUT} — 기간 규칙은 목록과 같다
     */
    public List<RepeatedLoginFailureResponse> repeatedFailures(LocalDate from, LocalDate to) {
        SearchPeriod period = period(from, to);
        return mapper.repeatedFailures(period.startInclusive(), period.endExclusive(), authProperties.maxFailedAttempts(), REPEATED_LIMIT).stream()
                .map(RepeatedLoginFailureResponse::masked).toList();
    }

    /** 기간 확정 (목록·반복 실패 공통) — 둘 다 비면 최근 {@value #DEFAULT_DAYS}일, 최대 3개월 */
    private SearchPeriod period(LocalDate from, LocalDate to) {
        return SearchPeriod.resolve(from, to, MAX_PERIOD, SearchPeriod.recentDays(DEFAULT_DAYS, clock));
    }

    /** 등록되지 않은 계정의 시도는 아이디를 가린다 */
    private static LoginHistoryResponse toResponse(LoginHistoryRow row) {
        boolean registered = row.userId() != null;
        return new LoginHistoryResponse(row.historyId(), row.createdAt(), row.userId(),
                registered ? row.loginId() : Masking.loginId(row.loginId()), registered, row.userName(),
                row.eventType(), row.failReason(), row.clientIp(), row.userAgent());
    }
}
