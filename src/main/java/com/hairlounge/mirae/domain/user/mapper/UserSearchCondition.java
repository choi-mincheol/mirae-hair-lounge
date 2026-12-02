package com.hairlounge.mirae.domain.user.mapper;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserStatus;

import java.time.OffsetDateTime;

/**
 * 사용자 목록 검색 조건 — Mapper 에 넘기는 값. (T02-01)
 *
 * @param keywordPattern LIKE 패턴용으로 {@code % _ \} 를 이스케이프한 검색어 (없으면 null) — 아이디·이름 부분 일치
 * @param role           역할 (없으면 전체)
 * @param status         상태 (없으면 전체)
 * @param inactiveBefore 이 시각 이전부터 접속하지 않은 계정만 (없으면 전체). 한 번도 로그인하지 않은 계정은 등록 일시로 판단
 */
public record UserSearchCondition(String keywordPattern, UserRole role, UserStatus status, OffsetDateTime inactiveBefore) {
}
