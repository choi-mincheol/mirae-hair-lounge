package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import com.hairlounge.mirae.domain.auth.mapper.LoginHistoryMapper;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 접속기록 저장기 — 로그인 성공·실패·잠금·로그아웃·토큰 재사용을 login_history 에 남긴다.
 * (T01-08 — F-AUTH-08, ISMS L-1 접속기록 보관, 2.9.4)
 *
 * <p><b>별도 트랜잭션(REQUIRES_NEW)</b>으로 저장하는 이유</p>
 * <ul>
 *   <li>로그인 실패는 예외로 끝나므로, 호출한 쪽 트랜잭션이 롤백돼도 <b>실패 기록은 반드시 남아야</b> 한다</li>
 *   <li>기록 저장이 실패해도 호출한 쪽 트랜잭션(로그인 실패 횟수 등)을 망가뜨리지 않는다
 *       (PostgreSQL 은 한 문장이 실패하면 같은 트랜잭션의 이후 문장이 모두 실패한다)</li>
 * </ul>
 *
 * <p><b>저장 실패 시</b>: 사용자 동작(로그인·로그아웃)은 막지 않고, 애플리케이션 로그에 ERROR 로 남긴다.
 * 접속기록 장애가 곧 업무 중단이 되지 않게 하기 위함이며, 운영자는 ERROR 로그로 장애를 알 수 있다.</p>
 *
 * <p>길이 제한: 아이디 50자, IP 45자, 브라우저 정보 300자 — 넘는 부분은 잘라서 저장한다 (긴 값으로 저장이 실패하지 않게).
 * 비밀번호·토큰은 받지도 저장하지도 않는다. (ISMS L-4)</p>
 */
@Component
public class LoginHistoryRecorder {

    private static final Logger log = LoggerFactory.getLogger(LoginHistoryRecorder.class);

    static final int LOGIN_ID_MAX = 50;
    static final int CLIENT_IP_MAX = 45;
    static final int USER_AGENT_MAX = 300;

    /** 아이디를 알 수 없을 때 (계정이 삭제되는 등 비정상) 저장하는 값 — login_id 는 NOT NULL */
    static final String UNKNOWN = "(unknown)";

    private final LoginHistoryMapper mapper;
    private final UserMapper userMapper;
    private final TransactionTemplate requiresNew;

    public LoginHistoryRecorder(LoginHistoryMapper mapper, UserMapper userMapper, PlatformTransactionManager transactionManager) {
        this.mapper = mapper;
        this.userMapper = userMapper;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** 로그인 성공 */
    public void loginSuccess(long userId, String loginId, ClientInfo client) {
        record(userId, loginId, LoginEventType.LOGIN_SUCCESS, null, client);
    }

    /**
     * 로그인 실패.
     *
     * @param userId 사용자 ID (없는 아이디·요청 한도 초과면 null)
     */
    public void loginFail(Long userId, String loginId, LoginFailReason reason, ClientInfo client) {
        record(userId, loginId, LoginEventType.LOGIN_FAIL, reason, client);
    }

    /** 연속 실패로 계정이 잠긴 순간 */
    public void accountLocked(long userId, String loginId, ClientInfo client) {
        record(userId, loginId, LoginEventType.ACCOUNT_LOCKED, LoginFailReason.LOCKED, client);
    }

    /** 로그아웃 — 토큰에는 아이디가 없으므로 DB 에서 찾는다 */
    public void logout(long userId, ClientInfo client) {
        recordForUser(userId, LoginEventType.LOGOUT, client);
    }

    /** Refresh Token 재사용 탐지 (탈취 의심) */
    public void tokenReuse(long userId, ClientInfo client) {
        recordForUser(userId, LoginEventType.TOKEN_REUSE, client);
    }

    private void recordForUser(long userId, LoginEventType eventType, ClientInfo client) {
        String loginId;
        try {
            loginId = userMapper.findById(userId).map(u -> u.loginId()).orElse(UNKNOWN);
        } catch (RuntimeException e) {
            loginId = UNKNOWN;
        }
        record(userId, loginId, eventType, null, client);
    }

    private void record(Long userId, String loginId, LoginEventType eventType, LoginFailReason reason, ClientInfo client) {
        String safeLoginId = loginId == null || loginId.isBlank() ? UNKNOWN : truncate(loginId.trim(), LOGIN_ID_MAX);
        String ip = client == null || client.ip() == null || client.ip().isBlank() ? UNKNOWN : truncate(client.ip(), CLIENT_IP_MAX);
        String userAgent = client == null ? null : truncate(client.userAgent(), USER_AGENT_MAX);
        try {
            requiresNew.executeWithoutResult(status ->
                    mapper.insert(userId, safeLoginId, eventType, reason, ip, userAgent));
        } catch (RuntimeException e) {
            // 예외 메시지에는 DB 가 돌려준 입력값(아이디 — 비밀번호를 잘못 넣은 값일 수 있음)이 섞일 수 있어 종류만 남긴다
            log.error("접속기록 저장 실패: event={}, userId={}, error={}", eventType, userId, e.getClass().getSimpleName());
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
