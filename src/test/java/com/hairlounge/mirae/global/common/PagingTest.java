package com.hairlounge.mirae.global.common;

import com.hairlounge.mirae.domain.user.domain.UserSortColumn;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 공통 페이징({@link PageRequest}, {@link PageResponse}, {@link Sort}) 단위 테스트. (T02-01)
 */
class PagingTest {

    private static final Sort<UserSortColumn> DEFAULT = new Sort<>(UserSortColumn.CREATED_AT, SortDirection.DESC);

    @Test
    @DisplayName("페이지 요청: OFFSET 계산, page 음수·size 0/101 거부 (최대 100)")
    void pageRequest() {
        assertThat(new PageRequest(3, 20).offset()).isEqualTo(60L);
        assertThat(new PageRequest(Integer.MAX_VALUE, 100).offset()).as("long 으로 계산해 넘치지 않음").isPositive();
        assertThatThrownBy(() -> new PageRequest(-1, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PageRequest(0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PageRequest(0, 101)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("페이지 응답: 전체 페이지 수 올림 계산, 0건이면 0페이지, 항목 변환 시 페이지 정보 유지")
    void pageResponse() {
        PageResponse<Integer> page = PageResponse.of(List.of(1, 2), new PageRequest(1, 20), 41);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.page()).isEqualTo(1);
        assertThat(PageResponse.of(List.of(), new PageRequest(0, 20), 0).totalPages()).isZero();
        assertThat(PageResponse.of(List.of(), new PageRequest(0, 20), 20).totalPages()).isEqualTo(1);

        PageResponse<String> mapped = page.map(String::valueOf);
        assertThat(mapped.content()).containsExactly("1", "2");
        assertThat(mapped.totalElements()).isEqualTo(41);
    }

    @Test
    @DisplayName("정렬: 비어 있으면 기본값, 방향 생략 시 오름차순, 대소문자 무시한 방향")
    void sortParse() {
        assertThat(Sort.parse(null, UserSortColumn.class, DEFAULT)).isEqualTo(DEFAULT);
        assertThat(Sort.parse(" ", UserSortColumn.class, DEFAULT)).isEqualTo(DEFAULT);
        assertThat(Sort.parse("loginId", UserSortColumn.class, DEFAULT))
                .isEqualTo(new Sort<>(UserSortColumn.LOGIN_ID, SortDirection.ASC));
        assertThat(Sort.parse("lastLoginAt,DESC", UserSortColumn.class, DEFAULT))
                .isEqualTo(new Sort<>(UserSortColumn.LAST_LOGIN_AT, SortDirection.DESC));
        assertThat(Sort.parse("userName, asc", UserSortColumn.class, DEFAULT))
                .isEqualTo(new Sort<>(UserSortColumn.USER_NAME, SortDirection.ASC));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"password_hash", "login_id", "loginId,up", "loginId,asc,x", "loginId;DROP TABLE app_user", ","})
    @DisplayName("정렬: 허용 목록에 없는 컬럼·잘못된 방향은 400 INVALID_INPUT (errors[].field=sort, 허용 목록 안내, 입력값 미포함)")
    void sortRejectsUnknown(String raw) {
        assertThatThrownBy(() -> Sort.parse(raw, UserSortColumn.class, DEFAULT))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).singleElement().satisfies(err -> {
                        assertThat(err.field()).isEqualTo("sort");
                        assertThat(err.reason()).contains("loginId", "userName", "lastLoginAt", "createdAt")
                                .doesNotContain("DROP");
                    });
                });
    }
}
