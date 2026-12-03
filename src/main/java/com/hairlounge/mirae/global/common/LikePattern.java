package com.hairlounge.mirae.global.common;

/**
 * 검색어를 SQL LIKE/ILIKE 패턴에 넣기 전 이스케이프한다. (T03-02 — T02-01 사용자 검색의 로직을 공통으로 옮김)
 *
 * <p>사용법: 서비스에서 {@code LikePattern.escape(keyword)} → XML 에서
 * {@code col ILIKE '%' || #{kw} || '%' ESCAPE '\'}. 검색어의 {@code \ % _} 가 와일드카드가 아니라 글자 그대로 찾히게 한다
 * (예: "a_b" 가 "axb" 와 일치하지 않게 — S-018).</p>
 */
public final class LikePattern {

    private LikePattern() {
    }

    /**
     * @return 앞뒤 공백을 지우고 {@code \ % _} 를 이스케이프한 검색어. null·공백뿐이면 null(조건 없음)
     */
    public static String escape(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
