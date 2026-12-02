package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import com.hairlounge.mirae.domain.auth.dto.LoginRequest;
import com.hairlounge.mirae.domain.auth.dto.LoginResponse;
import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 로그인 처리. (T01-03 — F-AUTH-01 로그인, F-AUTH-02 실패 잠금, ISMS A-4·A-5·W-11)
 *
 * <p><b>처리 순서</b></p>
 * <ol>
 *   <li>IP 요청 제한(분당 20회) — 넘으면 1초 지연 후 {@code LOGIN_FAILED} (사용자 조회도 하지 않음)</li>
 *   <li>아이디로 사용자 조회 — 없으면 {@code LOGIN_FAILED}</li>
 *   <li>비활성(DISABLED) — {@code LOGIN_FAILED} (아이디 없음과 같은 응답)</li>
 *   <li>잠김(LOCKED) — 잠금 시간이 남았으면 {@code ACCOUNT_LOCKED}, 지났으면 잠금을 풀고 계속</li>
 *   <li>비밀번호 불일치 — 실패 횟수 +1, 5회째면 30분 잠금 후 {@code ACCOUNT_LOCKED}, 아니면 {@code LOGIN_FAILED}</li>
 *   <li>성공 — 실패 횟수 초기화·최근 로그인 시각 → Redis 세션 생성 → Access Token 발급</li>
 * </ol>
 *
 * <p><b>계정 존재 여부를 숨기는 장치 (ISMS A-5)</b></p>
 * <ul>
 *   <li>아이디 없음·비밀번호 틀림·비활성·요청 과다 모두 같은 코드·문구({@code LOGIN_FAILED})</li>
 *   <li>아이디가 없을 때도 가짜 해시와 BCrypt 비교를 한 번 수행해 <b>응답 시간</b>을 맞춘다
 *       (비교를 건너뛰면 "빨리 실패하면 없는 아이디"라는 단서가 생긴다)</li>
 *   <li>실패 횟수는 응답에 넣지 않는다 (사용자 승인 2026-12-01)</li>
 * </ul>
 *
 * <p><b>트랜잭션</b>: 실패 횟수·잠금 기록은 예외({@link BusinessException})를 던져도 <b>롤백하지 않는다</b>
 * ({@code noRollbackFor}). 롤백되면 실패가 기록되지 않아 잠금이 영원히 걸리지 않는다.</p>
 *
 * <p><b>로그</b>: 비밀번호·토큰은 남기지 않는다. 아이디는 비밀번호를 잘못 입력한 값일 수 있어 남기지 않고, 사용자 ID 만 남긴다. (ISMS L-4)
 * 접속기록(DB login_history) 저장은 T01-08.</p>
 */
@Service
public class LoginService {

    private static final Logger log = LoggerFactory.getLogger(LoginService.class);

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final LoginRateLimiter rateLimiter;
    private final SessionStore sessionStore;
    private final JwtProvider jwtProvider;
    private final AuthProperties properties;
    private final Clock clock;
    /** 접속기록 저장 (T01-08) */
    private final LoginHistoryRecorder historyRecorder;

    /** 없는 아이디일 때 비교에 쓰는 가짜 해시 (기동 시 무작위 값으로 1회 생성 — 어떤 비밀번호와도 일치하지 않음) */
    private final String dummyPasswordHash;

    public LoginService(UserMapper userMapper, PasswordEncoder passwordEncoder, LoginRateLimiter rateLimiter,
                        SessionStore sessionStore, JwtProvider jwtProvider, AuthProperties properties, Clock clock,
                        LoginHistoryRecorder historyRecorder) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.sessionStore = sessionStore;
        this.jwtProvider = jwtProvider;
        this.properties = properties;
        this.clock = clock;
        this.historyRecorder = historyRecorder;
        this.dummyPasswordHash = passwordEncoder.encode(SecureTokens.newToken());
    }

    /**
     * 로그인한다.
     *
     * @param request   아이디·비밀번호
     * @param clientIp  접속 IP (요청 제한·세션 기록)
     * @param userAgent 브라우저 정보 (세션 기록)
     * @return 응답 본문과 쿠키로 내려줄 토큰
     * @throws BusinessException {@code LOGIN_FAILED}(401) 또는 {@code ACCOUNT_LOCKED}(401)
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public LoginResult login(LoginRequest request, String clientIp, String userAgent) {
        ClientInfo client = new ClientInfo(clientIp, userAgent);
        String loginId = request.loginId().trim();
        if (!rateLimiter.tryAcquire(clientIp)) {
            log.warn("로그인 요청 제한 초과: ip={}", clientIp);
            historyRecorder.loginFail(null, loginId, LoginFailReason.RATE_LIMITED, client);
            delayResponse();
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }

        Optional<AppUser> found = userMapper.findByLoginId(loginId);
        if (found.isEmpty()) {
            passwordEncoder.matches(request.password(), dummyPasswordHash); // 응답 시간 맞추기
            historyRecorder.loginFail(null, loginId, LoginFailReason.BAD_CREDENTIALS, client);
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }
        AppUser user = found.get();
        OffsetDateTime now = OffsetDateTime.now(clock);

        if (user.status() == UserStatus.DISABLED) {
            passwordEncoder.matches(request.password(), user.passwordHash()); // 응답 시간 맞추기
            log.info("비활성 계정 로그인 시도: userId={}", user.userId());
            historyRecorder.loginFail(user.userId(), user.loginId(), LoginFailReason.DISABLED, client);
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }
        if (user.status() == UserStatus.LOCKED) {
            if (isStillLocked(user, now)) {
                historyRecorder.loginFail(user.userId(), user.loginId(), LoginFailReason.LOCKED, client);
                throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
            }
            // 잠금 시간이 지났으면 자동 해제 — 실패 횟수도 처음부터 다시 센다
            userMapper.releaseExpiredLock(user.userId(), now);
        }

        if (!passwordEncoder.matches(request.password(), user.passwordHash())) {
            return failLogin(user, now, client);
        }

        userMapper.recordLoginSuccess(user.userId(), now);
        String sessionId = SecureTokens.newToken();
        String refreshToken = SecureTokens.newRefreshToken(sessionId);
        List<String> evicted = sessionStore.create(new LoginSession(sessionId, user.userId(), user.role(), user.userName(),
                SecureTokens.sha256(refreshToken), now.toInstant(), clientIp, userAgent, user.mustChangePassword()));
        if (!evicted.isEmpty()) {
            log.info("동시 로그인 한도 초과로 이전 세션 {}개 종료: userId={}", evicted.size(), user.userId());
        }
        String accessToken = jwtProvider.createAccessToken(user.userId(), user.role(), sessionId, user.userName(),
                user.mustChangePassword());

        historyRecorder.loginSuccess(user.userId(), user.loginId(), client);
        log.info("로그인 성공: userId={}", user.userId());
        return new LoginResult(
                new LoginResponse(user.userId(), user.userName(), user.role(), user.mustChangePassword()),
                accessToken, refreshToken);
    }

    /** 잠금 시간이 남아 있는지. 해제 시각이 없는 잠금은 계속 잠긴 것으로 본다 (안전한 쪽) */
    private static boolean isStillLocked(AppUser user, OffsetDateTime now) {
        return user.lockedUntil() == null || user.lockedUntil().isAfter(now);
    }

    /** 비밀번호 불일치 처리 — 실패 횟수를 올리고, 이번 실패로 잠겼으면 ACCOUNT_LOCKED */
    private LoginResult failLogin(AppUser user, OffsetDateTime now, ClientInfo client) {
        userMapper.recordLoginFailure(user.userId(), properties.maxFailedAttempts(), now.plus(properties.lockDuration()), now);
        historyRecorder.loginFail(user.userId(), user.loginId(), LoginFailReason.BAD_CREDENTIALS, client);
        AppUser updated = userMapper.findById(user.userId()).orElseThrow();
        if (updated.status() == UserStatus.LOCKED) {
            log.warn("로그인 {}회 연속 실패로 계정 잠금: userId={}", updated.failedLoginCount(), user.userId());
            // 이번 실패(BAD_CREDENTIALS)에 이어 "잠김" 사건을 따로 남긴다 — 조회 화면에서 잠금 시점을 바로 찾을 수 있게
            historyRecorder.accountLocked(user.userId(), user.loginId(), client);
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
        }
        throw new BusinessException(ErrorCode.LOGIN_FAILED);
    }

    /** 요청 제한에 걸린 응답을 늦춘다 — 자동화 도구의 시도 속도를 떨어뜨린다 */
    private void delayResponse() {
        try {
            Thread.sleep(properties.rateLimitDelay().toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
