package com.hairlounge.mirae.domain.user.domain;

import com.hairlounge.mirae.global.common.SortColumn;

/**
 * 사용자 목록 정렬 허용 컬럼 (화이트리스트). (T02-01 — 실제 컬럼명은 UserMapper.xml 의 {@code <choose>} 에서만 정한다)
 */
public enum UserSortColumn implements SortColumn {
    LOGIN_ID("loginId"),
    USER_NAME("userName"),
    LAST_LOGIN_AT("lastLoginAt"),
    CREATED_AT("createdAt");

    private final String property;

    UserSortColumn(String property) {
        this.property = property;
    }

    @Override
    public String property() {
        return property;
    }
}
