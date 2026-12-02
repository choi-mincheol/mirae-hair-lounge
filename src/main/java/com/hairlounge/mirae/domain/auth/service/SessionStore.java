package com.hairlounge.mirae.domain.auth.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 로그인 세션 저장소. (T01-03 생성, T01-04 존재 확인, T01-05 조회·연장·회전·삭제·블랙리스트 — 설계: docs/09-redis-guide.md 3~5장)
 *
 * <p>서비스는 이 인터페이스만 알고, Redis 키 이름·TTL·원자 처리 방식은 구현체({@link RedisSessionStore})에만 둔다.
 * → 서비스 단위 테스트는 Mock 으로, 구현체는 실제 Redis 로 검증한다.</p>
 */
public interface SessionStore {

    /**
     * 로그인 세션을 만들고 사용자별 세션 목록에 등록한다. 유휴 타임아웃(30분)이 지나면 자동으로 사라진다.
     * 사용자 세션이 한도(2개)를 넘으면 가장 오래된 세션부터 종료한다. (ISMS A-9)
     *
     * @return 한도 초과로 종료된 세션 ID 목록 (없으면 빈 목록)
     */
    List<String> create(LoginSession session);

    /** 세션이 살아 있는지 확인한다. */
    boolean exists(String sessionId);

    /** 세션 요약을 조회한다. 없으면 빈 Optional. */
    Optional<StoredSession> find(String sessionId);

    /**
     * 요청이 올 때마다 세션 TTL 을 다시 유휴 타임아웃(30분)으로 늘린다. (슬라이딩 유휴 타임아웃, ISMS A-8)
     *
     * @return 세션이 있어서 연장했으면 true
     */
    boolean touch(String sessionId);

    /**
     * Refresh Token 을 회전한다 — 비교와 교체를 Redis 안에서 한 번에(원자적으로) 처리한다.
     *
     * @param presentedHash 요청에 담긴 Refresh Token 의 해시
     * @param newHash       새 Refresh Token 의 해시
     * @param now           현재 시각 (유예 시간 판단)
     * @param gracePeriod   회전 직후 이전 토큰을 허용하는 유예 시간
     */
    RotationResult rotate(String sessionId, String presentedHash, String newHash, Instant now, Duration gracePeriod);

    /** 세션 하나를 종료한다 (로그아웃·절대 시간 만료). */
    void delete(String sessionId, long userId);

    /**
     * 사용자의 세션을 종료한다. (토큰 재사용 탐지, 비밀번호 변경·초기화, 계정 잠금 — T01-05·06, T02)
     *
     * @param keepSessionId 남길 세션 ID (지금 사용 중인 세션 — 비밀번호 변경 시). 모두 종료하려면 null
     * @return 종료한 세션 수
     */
    int deleteAllForUser(long userId, String keepSessionId);

    /** 비밀번호를 바꾼 세션의 "비밀번호 변경 필요" 표시를 지운다 — 이후 재발급되는 토큰에도 반영 (T01-06) */
    void markPasswordChanged(String sessionId);

    /** Access Token 을 남은 유효시간 동안 블랙리스트에 올린다 (로그아웃 즉시 무효화). 남은 시간이 0 이하면 아무것도 하지 않는다. */
    void blacklist(String tokenId, Duration remaining);

    /** 블랙리스트에 오른 Access Token 인지 */
    boolean isBlacklisted(String tokenId);
}
