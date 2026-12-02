package com.hairlounge.mirae.global.common;

/**
 * 정렬 가능한 컬럼 — API 별 <b>허용 목록(화이트리스트) enum</b> 이 구현한다. (T02-01, CLAUDE.md 5.3)
 *
 * <p>정렬 컬럼은 SQL 바인딩({@code #{}})으로 넣을 수 없어 흔히 {@code ${}} 를 쓰다 SQL Injection 이 생긴다.
 * 이 프로젝트는 요청 문자열을 enum 으로만 바꾸고, Mapper XML 에서 enum 값별로 정해진 컬럼명을 {@code <choose>} 로 고른다.</p>
 */
public interface SortColumn {

    /** API 에서 쓰는 이름 (예: {@code loginId}) — {@code sort=loginId,asc} */
    String property();
}
