package com.hairlounge.mirae.domain.user.api;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.dto.UserDetailResponse;
import com.hairlounge.mirae.domain.user.dto.UserSummaryResponse;
import com.hairlounge.mirae.domain.user.service.UserQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 사용자 관리 API — 관리자 전용. (T02-01 목록·상세, 명세: docs/menus/M02-user.md 3장)
 *
 * <p>권한: URL 규칙({@code /api/v1/users/**} → ADMIN, SecurityConfig)에 더해 {@code @PreAuthorize} 로 한 번 더 막는다.
 * ({@code /api/v1/users/me} 는 별도 컨트롤러 — 로그인 사용자 본인용)</p>
 */
@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminApiController {

    private final UserQueryService userQueryService;

    public UserAdminApiController(UserQueryService userQueryService) {
        this.userQueryService = userQueryService;
    }

    /**
     * 사용자 목록 → 200 페이지 응답.
     * 잘못된 역할·상태 값, 범위를 벗어난 page/size/inactiveDays, 허용되지 않은 정렬 → 400.
     */
    @GetMapping
    public PageResponse<UserSummaryResponse> list(
            @RequestParam(required = false) @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
            @RequestParam(required = false) UserRole role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) @Min(value = 1, message = "미접속 일수는 1 이상이어야 합니다.")
            @Max(value = 3650, message = "미접속 일수는 3650 이하여야 합니다.") Integer inactiveDays,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size,
            @RequestParam(required = false) String sort) {
        return userQueryService.search(keyword, role, status, inactiveDays, new PageRequest(page, size), sort);
    }

    /** 사용자 상세 → 200 / 404 {@code USER_NOT_FOUND} */
    @GetMapping("/{userId}")
    public UserDetailResponse detail(@PathVariable long userId) {
        return userQueryService.detail(userId);
    }
}
