package com.hairlounge.mirae.domain.auth.service;

/**
 * 로그인 세션 저장소. (T01-03, 설계: docs/09-redis-guide.md 5.3)
 *
 * <p>서비스는 이 인터페이스만 알고, Redis 키 이름·TTL 같은 저장 방식은 구현체({@link RedisSessionStore})에만 둔다.
 * → 서비스 단위 테스트는 Mock 으로 바꿔 끼우고, 구현체는 실제 Redis 로 따로 검증한다.</p>
 *
 * <p>생성(T01-03), 존재 확인(T01-04). TTL 연장(유휴 타임아웃)·삭제(로그아웃)·사용자별 목록(동시 세션 제한)은 T01-05.</p>
 */
public interface SessionStore {

    /** 로그인 세션을 만든다. 유휴 타임아웃(30분)이 지나면 자동으로 사라진다. */
    void create(LoginSession session);

    /**
     * 세션이 살아 있는지 확인한다. (T01-04 — 인증 필터가 매 요청 호출)
     * 로그아웃·강제 종료·유휴 타임아웃으로 세션이 없어지면, 아직 만료되지 않은 Access Token 도 인증되지 않는다.
     */
    boolean exists(String sessionId);
}
