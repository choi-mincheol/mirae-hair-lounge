package com.hairlounge.mirae.domain.system.api;

import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditLogQueryService;
import com.hairlounge.mirae.global.audit.AuditLogResponse;
import com.hairlounge.mirae.global.audit.AuditTargetType;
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

/**
 * 감사 로그 조회 API (관리자 전용) — T08-02 (F-SYS-02, 설계: docs/menus/M09-system.md 1.2·2장). 수정·삭제 API 는 없다.
 *
 * <p><b>권한</b>: URL 규칙({@code /api/v1/audit-logs/**} → ADMIN, SecurityConfig — 2026-12-08 승인)에 더해
 * {@code @PreAuthorize} 로 한 번 더 막는다. URL 규칙이 있어 일반 사용자는 날짜 형식이 틀려도 400 이 아니라 403 을 받는다 (S-042).</p>
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
@PreAuthorize("hasRole('ADMIN')")
public class AuditLogApiController {

    private final AuditLogQueryService queryService;

    public AuditLogApiController(AuditLogQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 감사 로그 목록 → 200 공통 페이지 응답, 최신순 고정.
     *
     * @param from       시작일 {@code yyyy-MM-dd} (한국 날짜, 포함) — 종료일과 함께. 둘 다 비우면 최근 7일
     * @param to         종료일 (포함) — 시작일보다 이르거나 3개월 초과면 400
     * @param loginId    행위자 아이디 (정확히 일치)
     * @param action     행위 — 정해진 값만 (그 밖의 값 400)
     * @param targetType 대상 종류 — 정해진 값만 (그 밖의 값 400)
     * @param targetId   대상 ID
     */
    @GetMapping
    public PageResponse<AuditLogResponse> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Size(max = 20, message = "아이디는 20자 이하로 입력해 주세요.") String loginId,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) AuditTargetType targetType,
            @RequestParam(required = false) Long targetId,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size) {
        return queryService.search(from, to, loginId, action, targetType, targetId, new PageRequest(page, size));
    }
}
