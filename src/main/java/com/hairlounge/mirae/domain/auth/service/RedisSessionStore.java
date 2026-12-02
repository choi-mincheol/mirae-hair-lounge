package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Redis 기반 로그인 세션 저장소. (T01-03, T01-05 — 키 설계: docs/02-architecture.md 4.3, docs/09-redis-guide.md 3장)
 *
 * <table>
 *   <caption>키</caption>
 *   <tr><th>키</th><th>자료형</th><th>TTL</th><th>내용</th></tr>
 *   <tr><td>{@code auth:session:{sid}}</td><td>Hash</td><td>30분 (요청마다 연장)</td>
 *       <td>userId, role, name, pwc(비밀번호 변경 필요), rtHash, prevRtHash, rotatedAt, loginAt, ip, ua</td></tr>
 *   <tr><td>{@code auth:user-sessions:{userId}}</td><td>Sorted Set</td><td>12시간</td><td>세션 ID (점수 = 로그인 시각) — 동시 세션 제한</td></tr>
 *   <tr><td>{@code auth:blacklist:{jti}}</td><td>String</td><td>Access Token 남은 시간</td><td>로그아웃된 Access Token</td></tr>
 * </table>
 *
 * <p><b>원자 처리 (Lua 스크립트)</b>: 여러 명령이 한 덩어리로 실행돼야 하는 작업은 Redis 안에서 Lua 로 실행한다.
 * 중간에 다른 요청이 끼어들거나 장애가 나도 "세션은 만들었는데 TTL 이 없음", "두 요청이 같은 토큰으로 동시에 회전 성공" 같은
 * 반쪽 상태가 생기지 않는다. (스크립트가 KEYS 외 키(다른 세션 키)를 지우는 것은 단일 Redis 운영이라 허용 — 클러스터에서는 불가)</p>
 *
 * <p>Refresh Token 원문은 저장하지 않는다 (SHA-256 해시만). 비밀번호·개인정보도 넣지 않는다.</p>
 */
@Component
public class RedisSessionStore implements SessionStore {

    /** 세션 키 접두사 */
    static final String SESSION_KEY_PREFIX = "auth:session:";
    /** 사용자별 세션 목록 키 접두사 */
    static final String USER_SESSIONS_KEY_PREFIX = "auth:user-sessions:";
    /** 블랙리스트 키 접두사 */
    static final String BLACKLIST_KEY_PREFIX = "auth:blacklist:";

    /** 브라우저 정보 최대 길이 (DB 접속기록과 같은 기준) */
    static final int MAX_USER_AGENT_LENGTH = 300;

    /**
     * 세션 생성 + 사용자 목록 등록 + 한도 초과분 정리.
     * KEYS[1]=세션 키, KEYS[2]=사용자 목록 키 / ARGV[1]=유휴 TTL초, [2]=절대 TTL초, [3]=최대 세션 수, [4]=sid, [5]=점수(로그인 ms),
     * [6]=세션 키 접두사, [7..]=Hash 필드·값
     */
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> CREATE_SCRIPT = new DefaultRedisScript<>("""
            redis.call('HSET', KEYS[1], unpack(ARGV, 7))
            redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
            redis.call('ZADD', KEYS[2], tonumber(ARGV[5]), ARGV[4])
            redis.call('EXPIRE', KEYS[2], tonumber(ARGV[2]))
            -- 이미 만료된 세션(키 없음)은 목록에서 정리
            for _, member in ipairs(redis.call('ZRANGE', KEYS[2], 0, -1)) do
              if redis.call('EXISTS', ARGV[6] .. member) == 0 then redis.call('ZREM', KEYS[2], member) end
            end
            -- 한도를 넘으면 가장 오래된(점수가 작은) 세션부터 종료
            local evicted = {}
            local over = redis.call('ZCARD', KEYS[2]) - tonumber(ARGV[3])
            if over > 0 then
              for _, member in ipairs(redis.call('ZRANGE', KEYS[2], 0, over - 1)) do
                redis.call('DEL', ARGV[6] .. member)
                redis.call('ZREM', KEYS[2], member)
                table.insert(evicted, member)
              end
            end
            return evicted
            """, List.class);

    /**
     * Refresh Token 회전 — 비교와 교체를 한 번에.
     * KEYS[1]=세션 키 / ARGV[1]=제시된 해시, [2]=새 해시, [3]=현재 ms, [4]=유예 ms, [5]=유휴 TTL초
     */
    private static final RedisScript<String> ROTATE_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[1]) == 0 then return 'NOT_FOUND' end
            local current = redis.call('HGET', KEYS[1], 'rtHash')
            if current == ARGV[1] then
              redis.call('HSET', KEYS[1], 'prevRtHash', current, 'rtHash', ARGV[2], 'rotatedAt', ARGV[3])
              redis.call('EXPIRE', KEYS[1], tonumber(ARGV[5]))
              return 'ROTATED'
            end
            local previous = redis.call('HGET', KEYS[1], 'prevRtHash')
            if previous and previous == ARGV[1] then
              local rotatedAt = tonumber(redis.call('HGET', KEYS[1], 'rotatedAt') or '0')
              if tonumber(ARGV[3]) - rotatedAt <= tonumber(ARGV[4]) then return 'GRACE' end
              return 'REUSED'
            end
            return 'INVALID'
            """, String.class);

    /**
     * 사용자 세션 일괄 종료 (남길 세션 제외).
     * KEYS[1]=사용자 목록 키 / ARGV[1]=세션 키 접두사, [2]=남길 sid (없으면 빈 문자열)
     */
    private static final RedisScript<Long> DELETE_USER_SESSIONS_SCRIPT = new DefaultRedisScript<>("""
            local count = 0
            for _, member in ipairs(redis.call('ZRANGE', KEYS[1], 0, -1)) do
              if member ~= ARGV[2] then
                redis.call('DEL', ARGV[1] .. member)
                redis.call('ZREM', KEYS[1], member)
                count = count + 1
              end
            end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;
    private final AuthProperties properties;

    public RedisSessionStore(StringRedisTemplate redis, AuthProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> create(LoginSession session) {
        List<String> args = new ArrayList<>(List.of(
                String.valueOf(properties.sessionIdleTimeout().toSeconds()),
                String.valueOf(properties.sessionAbsoluteTimeout().toSeconds()),
                String.valueOf(properties.maxSessionsPerUser()),
                session.sessionId(),
                String.valueOf(session.loginAt().toEpochMilli()),
                SESSION_KEY_PREFIX));
        Map<String, String> fields = Map.of(
                "userId", String.valueOf(session.userId()),
                "role", session.role().name(),
                "name", session.userName(),
                "rtHash", session.refreshTokenHash(),
                "loginAt", session.loginAt().toString(),
                "ip", session.clientIp(),
                "ua", truncate(session.userAgent()),
                "pwc", String.valueOf(session.mustChangePassword()));
        fields.forEach((field, value) -> {
            args.add(field);
            args.add(value);
        });
        List<String> evicted = redis.execute(CREATE_SCRIPT,
                List.of(sessionKey(session.sessionId()), userSessionsKey(session.userId())), args.toArray());
        return evicted == null ? List.of() : List.copyOf(evicted);
    }

    @Override
    public boolean exists(String sessionId) {
        return Boolean.TRUE.equals(redis.hasKey(sessionKey(sessionId)));
    }

    @Override
    public Optional<StoredSession> find(String sessionId) {
        Map<Object, Object> fields = redis.opsForHash().entries(sessionKey(sessionId));
        if (fields.isEmpty() || !fields.containsKey("userId") || !fields.containsKey("role")) {
            return Optional.empty();
        }
        try {
            return Optional.of(new StoredSession(sessionId,
                    Long.parseLong((String) fields.get("userId")),
                    UserRole.valueOf((String) fields.get("role")),
                    (String) fields.getOrDefault("name", ""),
                    Instant.parse((String) fields.get("loginAt")),
                    "true".equals(fields.get("pwc"))));
        } catch (RuntimeException e) {
            // 형식이 깨진 세션은 신뢰하지 않는다
            return Optional.empty();
        }
    }

    @Override
    public boolean touch(String sessionId) {
        return Boolean.TRUE.equals(redis.expire(sessionKey(sessionId), properties.sessionIdleTimeout()));
    }

    @Override
    public RotationResult rotate(String sessionId, String presentedHash, String newHash, Instant now, Duration gracePeriod) {
        String result = redis.execute(ROTATE_SCRIPT, List.of(sessionKey(sessionId)),
                presentedHash, newHash, String.valueOf(now.toEpochMilli()), String.valueOf(gracePeriod.toMillis()),
                String.valueOf(properties.sessionIdleTimeout().toSeconds()));
        return result == null ? RotationResult.INVALID : RotationResult.valueOf(result);
    }

    @Override
    public void delete(String sessionId, long userId) {
        redis.delete(sessionKey(sessionId));
        redis.opsForZSet().remove(userSessionsKey(userId), sessionId);
    }

    @Override
    public int deleteAllForUser(long userId, String keepSessionId) {
        Long count = redis.execute(DELETE_USER_SESSIONS_SCRIPT, List.of(userSessionsKey(userId)),
                SESSION_KEY_PREFIX, keepSessionId == null ? "" : keepSessionId);
        return count == null ? 0 : count.intValue();
    }

    @Override
    public void markPasswordChanged(String sessionId) {
        String key = sessionKey(sessionId);
        if (Boolean.TRUE.equals(redis.hasKey(key))) {
            redis.opsForHash().put(key, "pwc", "false");
        }
    }

    @Override
    public void blacklist(String tokenId, Duration remaining) {
        if (remaining == null || remaining.isZero() || remaining.isNegative()) {
            return;
        }
        redis.opsForValue().set(BLACKLIST_KEY_PREFIX + tokenId, "1", remaining);
    }

    @Override
    public boolean isBlacklisted(String tokenId) {
        return Boolean.TRUE.equals(redis.hasKey(BLACKLIST_KEY_PREFIX + tokenId));
    }

    private static String sessionKey(String sessionId) {
        return SESSION_KEY_PREFIX + sessionId;
    }

    private static String userSessionsKey(long userId) {
        return USER_SESSIONS_KEY_PREFIX + userId;
    }

    private static String truncate(String userAgent) {
        if (userAgent == null) {
            return "";
        }
        return userAgent.length() <= MAX_USER_AGENT_LENGTH ? userAgent : userAgent.substring(0, MAX_USER_AGENT_LENGTH);
    }
}
