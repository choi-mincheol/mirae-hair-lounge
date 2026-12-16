package com.hairlounge.mirae.global.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.session.web.http.DefaultCookieSerializer;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 세션 쿠키 읽기·쓰기 — 쿠키 값이 세션 ID 형식(UUID)일 때만 세션 ID 로 쓴다. (T11-01)
 *
 * <p>쿠키 값(Base64)을 풀었을 때 세션 ID 모양이 아닌 값 — 조작된 쿠키, 깨진 값, NUL 같은 제어 문자 —
 * 은 버린다(= 로그인하지 않은 요청). 그대로 두면 세션 저장소가 그 값을 DB 조회 파라미터로 보내
 * PostgreSQL 이 "invalid byte sequence" 오류를 내고 500 이 된다 (조작한 쿠키 하나로 서버 오류·오류 로그를 만들 수 있음).</p>
 *
 * <p>세션 ID 는 Spring Session 기본 생성기(UUID)가 만든다. 생성기를 바꾸면 이 형식도 같이 바꾼다.
 * 쿠키 속성(이름·HttpOnly·SameSite 등)은 {@code AuthConfig#sessionCookieSerializer} 에서 정한다.</p>
 */
public class SessionIdCookieSerializer extends DefaultCookieSerializer {

    /** 세션 ID 형식 — 소문자 UUID (8-4-4-4-12) */
    private static final Pattern SESSION_ID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    @Override
    public List<String> readCookieValues(HttpServletRequest request) {
        return super.readCookieValues(request).stream()
                .filter(value -> value != null && SESSION_ID.matcher(value).matches())
                .toList();
    }
}
