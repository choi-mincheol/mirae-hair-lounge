package com.hairlounge.mirae.domain.user.service;

import com.hairlounge.mirae.domain.auth.service.LoginSessionManager;
import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.dto.TemporaryPasswordResponse;
import com.hairlounge.mirae.domain.user.dto.UserCreateRequest;
import com.hairlounge.mirae.domain.user.dto.UserCreateResponse;
import com.hairlounge.mirae.domain.user.dto.UserDetailResponse;
import com.hairlounge.mirae.domain.user.dto.UserUpdateRequest;
import com.hairlounge.mirae.domain.user.mapper.PasswordHistoryMapper;
import com.hairlounge.mirae.domain.user.mapper.UserInsertParam;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 사용자 등록·수정·잠금 해제·비밀번호 초기화 (관리자). (T02-02 — F-USER-02~05, 설계: docs/menus/M02-user.md)
 *
 * <p><b>업무 규칙</b></p>
 * <ul>
 *   <li>등록: 아이디 중복 409 {@code LOGIN_ID_DUPLICATED}. 비밀번호는 서버가 만든 임시 비밀번호(응답에 1회), 첫 로그인 시 변경 강제</li>
 *   <li>수정: 보낸 항목만 바꾼다. 상태는 ACTIVE(잠금 해제·재활성)·DISABLED 만 지정 가능</li>
 *   <li>마지막 남은 관리자는 일반 사용자로 바꾸거나 비활성화할 수 없다 → 409 {@code LAST_ADMIN_REQUIRED}
 *       (관리자 행을 잠근 뒤 세어 동시 요청에도 정확)</li>
 *   <li>본인 계정의 역할 변경·비활성화·비밀번호 초기화 불가 → 409 {@code SELF_CHANGE_NOT_ALLOWED} (본인 이름 변경은 가능)</li>
 *   <li>역할·상태가 바뀌면 대상의 <b>모든 로그인 세션 종료</b> — 세션에 저장된 역할이 즉시 반영되도록 다시 로그인하게 한다</li>
 *   <li>비밀번호 초기화: 이전 해시는 이력에 보관(재사용 금지 대상), 잠긴 계정은 잠금 해제, 모든 세션 종료</li>
 * </ul>
 *
 * <p><b>감사 로그</b> (T08-01): 등록 {@code CREATE}, 수정은 한 요청에 한 줄 — 역할이 바뀌면 {@code CHANGE_ROLE},
 * 잠긴 계정을 정상으로 바꾸면 {@code UNLOCK}, 그 밖에는 {@code UPDATE} (실제로 바뀐 항목이 없으면 기록하지 않음),
 * 비밀번호 초기화 {@code RESET_PASSWORD}. 업무와 같은 트랜잭션이며, 되돌릴 수 없는 세션 종료(세션 저장소는 별도 트랜잭션으로 바로 반영)보다 <b>먼저</b> 기록한다.
 * 애플리케이션 로그도 함께 남긴다. 임시 비밀번호·해시는 어디에도 기록하지 않는다. (ISMS L-4)</p>
 */
@Service
@Transactional
public class UserCommandService {

    private static final Logger log = LoggerFactory.getLogger(UserCommandService.class);

    /** 비밀번호 이력 보관 개수 (PasswordChangeService 와 같은 규칙) */
    static final int HISTORY_SIZE = PasswordChangeService.HISTORY_SIZE;

    private final UserMapper userMapper;
    private final PasswordHistoryMapper passwordHistoryMapper;
    private final PasswordEncoder passwordEncoder;
    private final TemporaryPasswordGenerator passwordGenerator;
    private final LoginSessionManager sessionManager;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public UserCommandService(UserMapper userMapper, PasswordHistoryMapper passwordHistoryMapper,
                              PasswordEncoder passwordEncoder, TemporaryPasswordGenerator passwordGenerator,
                              LoginSessionManager sessionManager, AuditLogger auditLogger, Clock clock) {
        this.userMapper = userMapper;
        this.passwordHistoryMapper = passwordHistoryMapper;
        this.passwordEncoder = passwordEncoder;
        this.passwordGenerator = passwordGenerator;
        this.sessionManager = sessionManager;
        this.auditLogger = auditLogger;
        this.clock = clock;
    }

    /**
     * 사용자를 등록한다.
     *
     * @param actorId 등록하는 관리자 ID
     * @throws BusinessException 409 {@code LOGIN_ID_DUPLICATED}
     */
    public UserCreateResponse create(long actorId, UserCreateRequest request) {
        if (userMapper.findByLoginId(request.loginId()).isPresent()) {
            throw new BusinessException(ErrorCode.LOGIN_ID_DUPLICATED);
        }
        String temporaryPassword = passwordGenerator.generate(request.loginId());
        UserInsertParam param = new UserInsertParam(request.loginId(), passwordEncoder.encode(temporaryPassword),
                request.userName().trim(), request.role(), true, OffsetDateTime.now(clock), actorId);
        try {
            userMapper.insert(param);
        } catch (DuplicateKeyException e) {
            // 위의 확인과 등록 사이에 같은 아이디가 먼저 등록된 경우 (동시 요청)
            throw new BusinessException(ErrorCode.LOGIN_ID_DUPLICATED);
        }
        auditLogger.record(actorId, AuditAction.CREATE, AuditTargetType.USER, param.getUserId(), AuditChanges.create()
                .target("loginId", request.loginId()).target("userName", param.getUserName()).value("role", request.role()));
        log.info("사용자 등록: userId={}, role={}, by={}", param.getUserId(), request.role(), actorId);
        return new UserCreateResponse(param.getUserId(), request.loginId(), temporaryPassword);
    }

    /**
     * 사용자 정보를 바꾼다 (이름·역할·상태, 잠금 해제).
     *
     * @param actorId 수정하는 관리자 ID
     * @throws BusinessException 400 바꿀 항목 없음·LOCKED 지정 / 404 / 409 마지막 관리자·본인 변경
     */
    public UserDetailResponse update(long actorId, long userId, UserUpdateRequest request) {
        if (request.isEmpty()) {
            throw invalid("request", "바꿀 항목(이름·역할·상태)을 하나 이상 보내 주세요.");
        }
        if (request.status() == UserStatus.LOCKED) {
            throw invalid("status", "상태는 ACTIVE(정상) 또는 DISABLED(비활성)만 지정할 수 있습니다.");
        }
        boolean roleOrStatusRequested = request.role() != null || request.status() != null;
        // 관리자 수가 줄 수 있는 요청이면 관리자 행부터 잠근다 (대상 조회보다 먼저 — 동시 요청 시 최신 값으로 판단)
        List<Long> activeAdmins = roleOrStatusRequested ? userMapper.lockActiveAdmins() : List.of();
        AppUser target = findUser(userId);

        boolean roleChanged = request.role() != null && request.role() != target.role();
        boolean statusChanged = request.status() != null && request.status() != target.status();
        if (actorId == userId && (roleChanged || (statusChanged && request.status() == UserStatus.DISABLED))) {
            throw new BusinessException(ErrorCode.SELF_CHANGE_NOT_ALLOWED);
        }
        boolean losesAdmin = target.role() == UserRole.ADMIN && target.status() != UserStatus.DISABLED
                && (request.role() == UserRole.USER || request.status() == UserStatus.DISABLED);
        if (losesAdmin && activeAdmins.size() <= 1) {
            throw new BusinessException(ErrorCode.LAST_ADMIN_REQUIRED);
        }

        // ACTIVE 로 바꾸면(잠금 해제·재활성) 실패 횟수와 잠금 시각도 비운다
        boolean clearLock = statusChanged && request.status() == UserStatus.ACTIVE;
        String userName = request.userName() == null ? null : request.userName().trim();
        userMapper.updateByAdmin(userId, userName, request.role(), statusChanged ? request.status() : null, clearLock,
                OffsetDateTime.now(clock), actorId);
        recordUpdate(actorId, target, userName, roleChanged ? request.role() : target.role(),
                statusChanged ? request.status() : target.status());

        if (roleChanged || statusChanged) {
            int terminated = sessionManager.endAllForUser(userId, null);
            log.info("사용자 수정: userId={}, role {}→{}, status {}→{}, 종료한 세션 {}개, by={}", userId, target.role(),
                    Objects.requireNonNullElse(request.role(), target.role()), target.status(),
                    statusChanged ? request.status() : target.status(), terminated, actorId);
        } else {
            log.info("사용자 이름 수정: userId={}, by={}", userId, actorId);
        }
        return UserDetailResponse.from(findUser(userId));
    }

    /**
     * 비밀번호를 초기화하고 임시 비밀번호를 돌려준다.
     *
     * @throws BusinessException 404 / 409 본인 계정
     */
    public TemporaryPasswordResponse resetPassword(long actorId, long userId) {
        if (actorId == userId) {
            throw new BusinessException(ErrorCode.SELF_CHANGE_NOT_ALLOWED);
        }
        AppUser target = findUser(userId);
        String temporaryPassword = passwordGenerator.generate(target.loginId());
        OffsetDateTime now = OffsetDateTime.now(clock);

        userMapper.resetPasswordByAdmin(userId, passwordEncoder.encode(temporaryPassword), now, actorId);
        passwordHistoryMapper.insert(userId, target.passwordHash(),
                target.passwordChangedAt() != null ? target.passwordChangedAt() : now);
        passwordHistoryMapper.deleteOlderThan(userId, HISTORY_SIZE);
        // 세션 종료(되돌릴 수 없음 — 세션 저장소는 별도 트랜잭션)보다 먼저 기록한다. 임시 비밀번호·해시는 넣지 않는다
        auditLogger.record(actorId, AuditAction.RESET_PASSWORD, AuditTargetType.USER, userId, AuditChanges.create()
                .target("loginId", target.loginId()).change("status", target.status(), UserStatus.ACTIVE));
        int terminated = sessionManager.endAllForUser(userId, null);

        log.info("비밀번호 초기화: userId={}, 이전 상태={}, 종료한 세션 {}개, by={}", userId, target.status(), terminated, actorId);
        return new TemporaryPasswordResponse(temporaryPassword);
    }

    /**
     * 사용자 수정 감사 로그 — 한 요청에 한 줄. 역할 변경 &gt; 잠금 해제(LOCKED → ACTIVE) &gt; 수정 순으로 행위를 정한다.
     * 실제로 바뀐 항목이 없으면 남기지 않는다.
     */
    private void recordUpdate(long actorId, AppUser before, String newName, UserRole newRole, UserStatus newStatus) {
        AuditChanges changes = AuditChanges.create().target("loginId", before.loginId())
                .change("userName", before.userName(), newName == null ? before.userName() : newName)
                .change("role", before.role(), newRole)
                .change("status", before.status(), newStatus);
        if (!changes.hasChanges()) {
            return;
        }
        AuditAction action = newRole != before.role() ? AuditAction.CHANGE_ROLE
                : before.status() == UserStatus.LOCKED && newStatus == UserStatus.ACTIVE ? AuditAction.UNLOCK
                : AuditAction.UPDATE;
        auditLogger.record(actorId, action, AuditTargetType.USER, before.userId(), changes);
    }

    private AppUser findUser(long userId) {
        return userMapper.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }

    private static BusinessException invalid(String field, String reason) {
        return new BusinessException(ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail(field, reason)));
    }
}
