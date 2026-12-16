package com.hairlounge.mirae.domain.user.api;

import com.hairlounge.mirae.domain.auth.service.LoginSessionManager;
import com.hairlounge.mirae.domain.user.dto.MeResponse;
import com.hairlounge.mirae.domain.user.dto.PasswordChangeRequest;
import com.hairlounge.mirae.domain.user.service.PasswordChangeService;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 내 정보 API — 로그인한 본인만 대상. (T01-06, 명세: docs/menus/M01-auth.md 3장)
 *
 * <p>권한: 로그인 사용자 (SecurityConfig 의 {@code /api/v1/users/me/**} 규칙 — 관리자 전용 사용자 관리 API 보다 먼저 적용).
 * 비밀번호 변경이 필요한 상태에서도 호출할 수 있다. (PasswordChangeRequiredFilter 허용 목록)</p>
 */
@RestController
@RequestMapping("/api/v1/users/me")
public class UserMeApiController {

    private final PasswordChangeService passwordChangeService;
    private final LoginSessionManager sessionManager;

    public UserMeApiController(PasswordChangeService passwordChangeService, LoginSessionManager sessionManager) {
        this.passwordChangeService = passwordChangeService;
        this.sessionManager = sessionManager;
    }

    /** 내 정보 → 200 */
    @GetMapping
    public MeResponse me(@AuthenticationPrincipal LoginUser loginUser) {
        return passwordChangeService.me(loginUser);
    }

    /**
     * 비밀번호를 바꾼다 → 204.
     *
     * <p>지금 쓰는 세션만 남기고 같은 사용자의 다른 세션은 서비스에서 모두 종료한다. 이어서 현재 세션의 로그인 사용자에서
     * "비밀번호 변경 필요" 표시를 내린다 — 내리지 않으면 다음 요청도 비밀번호 변경 화면으로 막히기 때문이다 (T11-01: 토큰 재발급 대신 세션 갱신).</p>
     */
    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal LoginUser loginUser,
                                               @Valid @RequestBody PasswordChangeRequest request,
                                               HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        passwordChangeService.changePassword(loginUser, request, LoginSessionManager.currentSessionId(httpRequest));
        sessionManager.updateCurrentUser(loginUser.passwordChanged(), httpRequest, httpResponse);
        return ResponseEntity.noContent().build();
    }
}
