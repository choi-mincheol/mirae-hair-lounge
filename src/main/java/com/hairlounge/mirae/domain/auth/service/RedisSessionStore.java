package com.hairlounge.mirae.domain.auth.service;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Redis 기반 로그인 세션 저장소. (T01-03, 키 설계: docs/02-architecture.md 4.3, docs/09-redis-guide.md 3장)
 *
 * <p><b>키</b>: {@code auth:session:{sid}} (Hash) — 필드 {@code userId}, {@code rtHash}, {@code loginAt}, {@code ip}, {@code ua}<br>
 * <b>TTL</b>: 유휴 타임아웃(30분). 요청마다 다시 30분으로 늘리는 처리는 인증 필터(T01-04/05)에서 한다.</p>
 *
 * <p>값 저장과 TTL 설정을 MULTI/EXEC(트랜잭션)로 한 번에 실행한다.
 * 둘 사이에 장애가 나서 <b>TTL 없는 세션 키가 영원히 남는 일</b>(= 자동 로그아웃이 안 되는 세션)을 막기 위함이다.</p>
 *
 * <p>Refresh Token 원문은 저장하지 않는다 (SHA-256 해시만). 비밀번호·개인정보도 넣지 않는다.</p>
 */
@Component
public class RedisSessionStore implements SessionStore {

    /** 세션 키 접두사 */
    static final String SESSION_KEY_PREFIX = "auth:session:";

    /** 브라우저 정보 최대 길이 (DB 접속기록과 같은 기준) */
    static final int MAX_USER_AGENT_LENGTH = 300;

    private final StringRedisTemplate redis;
    private final AuthProperties properties;

    public RedisSessionStore(StringRedisTemplate redis, AuthProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    @Override
    public void create(LoginSession session) {
        String key = SESSION_KEY_PREFIX + session.sessionId();
        Map<String, String> fields = Map.of(
                "userId", String.valueOf(session.userId()),
                "rtHash", session.refreshTokenHash(),
                "loginAt", session.loginAt().toString(),
                "ip", session.clientIp(),
                "ua", truncate(session.userAgent()));

        redis.execute(new SessionCallback<Object>() {
            @Override
            @SuppressWarnings("unchecked")
            public Object execute(RedisOperations operations) throws DataAccessException {
                RedisOperations<String, String> ops = (RedisOperations<String, String>) operations;
                ops.multi();
                ops.opsForHash().putAll(key, fields);
                ops.expire(key, properties.sessionIdleTimeout());
                return ops.exec();
            }
        });
    }

    @Override
    public boolean exists(String sessionId) {
        return Boolean.TRUE.equals(redis.hasKey(SESSION_KEY_PREFIX + sessionId));
    }

    private static String truncate(String userAgent) {
        if (userAgent == null) {
            return "";
        }
        return userAgent.length() <= MAX_USER_AGENT_LENGTH ? userAgent : userAgent.substring(0, MAX_USER_AGENT_LENGTH);
    }
}
