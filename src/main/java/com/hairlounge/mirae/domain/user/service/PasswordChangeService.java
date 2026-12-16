package com.hairlounge.mirae.domain.user.service;

import com.hairlounge.mirae.domain.auth.service.LoginSessionManager;
import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.dto.MeResponse;
import com.hairlounge.mirae.domain.user.dto.PasswordChangeRequest;
import com.hairlounge.mirae.domain.user.mapper.PasswordHistoryMapper;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.security.LoginUser;
import com.hairlounge.mirae.global.security.PasswordPolicy;
import com.hairlounge.mirae.global.security.PasswordPolicyViolation;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 내 정보 조회와 비밀번호 변경. (T01-06 — F-AUTH-05 비밀번호 변경, F-AUTH-06 최초 로그인 변경 강제, ISMS A-2·A-6·A-7)
 *
 * <p><b>비밀번호 변경 규칙</b> (검사 순서)</p>
 * <ol>
 *   <li>현재 비밀번호 확인 — 틀리면 {@code CURRENT_PASSWORD_MISMATCH}</li>
 *   <li>새 비밀번호와 확인 입력 일치 — 다르면 {@code PASSWORD_CONFIRM_MISMATCH}</li>
 *   <li>작성 규칙(PasswordPolicy) — 위반 항목을 모두 {@code errors[]} 로 ({@code PASSWORD_POLICY_VIOLATION})</li>
 *   <li>현재 비밀번호·최근 2개와 같으면 {@code PASSWORD_REUSED} (ISMS A-7)</li>
 * </ol>
 *
 * <p><b>변경 후 처리</b>: 새 해시 저장(변경 시각 갱신·변경 강제 해제) → 이전 해시를 이력에 보관(최근 2개만 유지)
 * → <b>지금 쓰는 세션을 뺀 다른 세션 모두 종료</b>(유출된 비밀번호로 로그인한 상대를 즉시 쫓아냄).
 * 현재 세션의 변경 강제 표시 해제는 요청·응답이 필요해 컨트롤러가 한다 ({@code LoginSessionManager#updateCurrentUser}).</p>
 *
 * <p>비밀번호·해시는 로그에 남기지 않는다. (ISMS L-4)</p>
 */
@Service
public class PasswordChangeService {

    private static final Logger log = LoggerFactory.getLogger(PasswordChangeService.class);

    /** 비밀번호 변경 권고 주기 (ISMS A-7 — 권고, 강제 아님) */
    static final Duration PASSWORD_MAX_AGE = Duration.ofDays(90);

    /** 재사용을 막는 최근 이력 수 */
    static final int HISTORY_SIZE = 2;

    private final UserMapper userMapper;
    private final PasswordHistoryMapper passwordHistoryMapper;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final LoginSessionManager sessionManager;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public PasswordChangeService(UserMapper userMapper, PasswordHistoryMapper passwordHistoryMapper,
                                 PasswordEncoder passwordEncoder, PasswordPolicy passwordPolicy,
                                 LoginSessionManager sessionManager, AuditLogger auditLogger, Clock clock) {
        this.userMapper = userMapper;
        this.passwordHistoryMapper = passwordHistoryMapper;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.sessionManager = sessionManager;
        this.auditLogger = auditLogger;
        this.clock = clock;
    }

    /** 내 정보를 조회한다. */
    @Transactional(readOnly = true)
    public MeResponse me(LoginUser loginUser) {
        AppUser user = findUser(loginUser);
        OffsetDateTime changedAt = user.passwordChangedAt();
        boolean expired = changedAt == null || changedAt.plus(PASSWORD_MAX_AGE).isBefore(OffsetDateTime.now(clock));
        return new MeResponse(user.userId(), user.loginId(), user.userName(), user.role(), user.mustChangePassword(), expired);
    }

    /**
     * 비밀번호를 바꾼다.
     *
     * @param currentSessionId 지금 쓰는 세션 ID — 이 세션만 남기고 같은 사용자의 다른 세션을 종료한다 (없으면 null → 전부 종료)
     * @throws BusinessException 400 (규칙 위반·확인 불일치·현재 비밀번호 틀림·재사용)
     */
    @Transactional
    public void changePassword(LoginUser loginUser, PasswordChangeRequest request, String currentSessionId) {
        AppUser user = findUser(loginUser);

        if (!passwordEncoder.matches(request.currentPassword(), user.passwordHash())) {
            throw new BusinessException(ErrorCode.CURRENT_PASSWORD_MISMATCH);
        }
        if (!request.newPassword().equals(request.newPasswordConfirm())) {
            throw new BusinessException(ErrorCode.PASSWORD_CONFIRM_MISMATCH);
        }
        List<PasswordPolicyViolation> violations = passwordPolicy.validate(request.newPassword(), user.loginId());
        if (!violations.isEmpty()) {
            List<FieldErrorDetail> errors = violations.stream()
                    .map(v -> new FieldErrorDetail("newPassword", v.getMessage()))
                    .toList();
            throw new BusinessException(ErrorCode.PASSWORD_POLICY_VIOLATION, null, errors);
        }
        if (isReused(request.newPassword(), user)) {
            throw new BusinessException(ErrorCode.PASSWORD_REUSED);
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        userMapper.updatePassword(user.userId(), passwordEncoder.encode(request.newPassword()), now, user.userId());
        passwordHistoryMapper.insert(user.userId(), user.passwordHash(),
                user.passwordChangedAt() != null ? user.passwordChangedAt() : now);
        passwordHistoryMapper.deleteOlderThan(user.userId(), HISTORY_SIZE);
        // 감사 로그 (T08-01): 같은 트랜잭션, 되돌릴 수 없는 세션 종료(세션 저장소는 별도 트랜잭션으로 바로 반영)보다 먼저. 비밀번호·해시는 넣지 않는다
        auditLogger.record(user.userId(), AuditAction.CHANGE_PASSWORD, AuditTargetType.USER, user.userId(),
                AuditChanges.create().target("loginId", user.loginId()));

        int terminated = sessionManager.endAllForUser(user.userId(), currentSessionId);
        log.info("비밀번호 변경: userId={}, 종료한 다른 세션 {}개", user.userId(), terminated);
    }

    /** 현재 비밀번호 또는 최근 이력과 같은지 (해시는 salt 가 달라 직접 비교할 수 없으므로 matches 로 하나씩 확인) */
    private boolean isReused(String newPassword, AppUser user) {
        if (passwordEncoder.matches(newPassword, user.passwordHash())) {
            return true;
        }
        return passwordHistoryMapper.findRecentHashes(user.userId(), HISTORY_SIZE).stream()
                .anyMatch(hash -> passwordEncoder.matches(newPassword, hash));
    }

    /** 로그인 사용자의 DB 계정. 없으면(삭제 등 비정상) 다시 로그인하게 한다 */
    private AppUser findUser(LoginUser loginUser) {
        return userMapper.findById(loginUser.userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }
}
