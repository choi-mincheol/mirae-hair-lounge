package com.hairlounge.mirae.domain.system.api;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.dto.LoginHistoryResponse;
import com.hairlounge.mirae.domain.auth.dto.RepeatedLoginFailureResponse;
import com.hairlounge.mirae.domain.auth.service.LoginHistoryQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 접속기록 조회 API (관리자 전용) — T08-02b (F-SYS-03·ISMS L-5, 설계: docs/menus/M09-system.md 1.3·2장). 수정·삭제 API 는 없다.
 *
 * <p><b>권한</b>: URL 규칙({@code SYSTEM_MENU_APIS} → ADMIN, SecurityConfig — 2026-12-08 승인)에 더해 {@code @PreAuthorize}.
 * 일반 사용자는 입력이 틀려도 400 이 아니라 403 (S-042).</p>
 */
@RestController
@RequestMapping("/api/v1/login-histories")
@PreAuthorize("hasRole('ADMIN')")
public class LoginHistoryApiController {

    private final LoginHistoryQueryService queryService;

    public LoginHistoryApiController(LoginHistoryQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 접속기록 목록 → 200 공통 페이지 응답, 최신순 고정.
     *
     * @param from      시작일 {@code yyyy-MM-dd} (한국 날짜, 포함) — 종료일과 함께. 둘 다 비우면 최근 30일
     * @param to        종료일 (포함) — 시작일보다 이르거나 3개월 초과면 400
     * @param loginId   입력된 아이디 (정확히 일치)
     * @param eventType 이벤트 — 정해진 값만 (그 밖의 값 400)
     * @param clientIp  접속 IP (정확히 일치)
     */
    @GetMapping
    public PageResponse<LoginHistoryResponse> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Size(max = 50, message = "아이디는 50자 이하로 입력해 주세요.") String loginId,
            @RequestParam(required = false) LoginEventType eventType,
            @RequestParam(required = false) @Size(max = 45, message = "IP 는 45자 이하로 입력해 주세요.") String clientIp,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size) {
        return queryService.search(from, to, loginId, eventType, clientIp, new PageRequest(page, size));
    }

    /**
     * 반복 실패 계정 → 200 목록 — 기간 안 로그인 실패가 잠금 기준 이상인 아이디 (실패 많은 순, 최대 20개).
     * 기간 규칙은 목록과 같다.
     */
    @GetMapping("/repeated-failures")
    public List<RepeatedLoginFailureResponse> repeatedFailures(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return queryService.repeatedFailures(from, to);
    }
}
