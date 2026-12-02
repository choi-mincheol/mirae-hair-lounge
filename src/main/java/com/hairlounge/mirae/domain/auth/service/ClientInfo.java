package com.hairlounge.mirae.domain.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;

/**
 * 요청한 클라이언트 정보 — 접속기록(IP·브라우저)용. (T01-08)
 *
 * <p>IP 는 {@code getRemoteAddr()} 를 그대로 쓴다. 개인 PC 단독 운영이라 프록시가 없으므로
 * 위조 가능한 {@code X-Forwarded-For} 헤더는 믿지 않는다.</p>
 *
 * @param ip        접속 IP
 * @param userAgent 브라우저 정보 (없으면 null)
 */
public record ClientInfo(String ip, String userAgent) {

    /** 요청에서 만든다 */
    public static ClientInfo from(HttpServletRequest request) {
        return new ClientInfo(request.getRemoteAddr(), request.getHeader(HttpHeaders.USER_AGENT));
    }
}
