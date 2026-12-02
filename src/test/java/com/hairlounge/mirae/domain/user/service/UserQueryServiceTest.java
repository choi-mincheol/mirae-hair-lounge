package com.hairlounge.mirae.domain.user.service;

import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserSortColumn;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.dto.UserDetailResponse;
import com.hairlounge.mirae.domain.user.dto.UserSummaryResponse;
import com.hairlounge.mirae.domain.user.mapper.UserMapper;
import com.hairlounge.mirae.domain.user.mapper.UserSearchCondition;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link UserQueryService} 단위 테스트. (T02-01 — Mapper 는 Mock)
 */
class UserQueryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T00:00:00Z");
    private static final OffsetDateTime NOW_ODT = NOW.atOffset(ZoneOffset.UTC);

    private final UserMapper userMapper = mock(UserMapper.class);
    private final UserQueryService service = new UserQueryService(userMapper, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("목록: 조건·정렬·LIMIT/OFFSET 을 Mapper 에 넘기고 전체 건수로 페이지 응답을 만든다")
    void searchPassesConditions() {
        UserSummaryResponse row = new UserSummaryResponse(1L, "admin", "최대표", UserRole.ADMIN, UserStatus.ACTIVE,
                false, null, NOW_ODT);
        given(userMapper.count(any())).willReturn(41L);
        given(userMapper.search(any(), any(), anyInt(), anyLong())).willReturn(List.of(row));

        PageResponse<UserSummaryResponse> page = service.search(" 최대 ", UserRole.ADMIN, UserStatus.ACTIVE, 90,
                new PageRequest(2, 20), "loginId,desc");

        ArgumentCaptor<UserSearchCondition> condition = ArgumentCaptor.forClass(UserSearchCondition.class);
        verify(userMapper).search(condition.capture(), eq(new Sort<>(UserSortColumn.LOGIN_ID, SortDirection.DESC)),
                eq(20), eq(40L));
        assertThat(condition.getValue().keywordPattern()).isEqualTo("최대");
        assertThat(condition.getValue().role()).isEqualTo(UserRole.ADMIN);
        assertThat(condition.getValue().status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(condition.getValue().inactiveBefore()).isEqualTo(NOW_ODT.minusDays(90));
        assertThat(page.content()).containsExactly(row);
        assertThat(page.totalElements()).isEqualTo(41);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    @DisplayName("목록: 조건이 없으면 모두 null, 정렬 없으면 최근 등록순, 0건이면 목록 조회를 생략")
    void searchDefaults() {
        given(userMapper.count(any())).willReturn(0L);

        PageResponse<UserSummaryResponse> page = service.search("  ", null, null, null, new PageRequest(0, 20), null);

        verify(userMapper).count(new UserSearchCondition(null, null, null, null));
        verify(userMapper, never()).search(any(), any(), anyInt(), anyLong());
        assertThat(page.content()).isEmpty();
        assertThat(page.totalPages()).isZero();
        assertThat(UserQueryService.DEFAULT_SORT).isEqualTo(new Sort<>(UserSortColumn.CREATED_AT, SortDirection.DESC));
    }

    @Test
    @DisplayName("허용되지 않은 정렬은 DB 조회 전에 400 INVALID_INPUT")
    void invalidSort() {
        assertThatThrownBy(() -> service.search(null, null, null, null, new PageRequest(0, 20), "password_hash"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        verifyNoInteractions(userMapper);
    }

    @Test
    @DisplayName("검색어 LIKE 이스케이프: % _ \\ 는 글자 그대로 찾도록 앞에 \\ 를 붙인다")
    void likePatternEscapes() {
        assertThat(UserQueryService.toLikePattern("50%_a\\b")).isEqualTo("50\\%\\_a\\\\b");
        assertThat(UserQueryService.toLikePattern(null)).isNull();
        assertThat(UserQueryService.toLikePattern(" ")).isNull();
    }

    @Test
    @DisplayName("상세: 해시를 뺀 상세 응답, 없으면 404 USER_NOT_FOUND")
    void detail() {
        given(userMapper.findById(7L)).willReturn(Optional.of(new AppUser(7L, "user07", "{bcrypt}secret-hash", "김직원",
                UserRole.USER, UserStatus.LOCKED, 5, NOW_ODT.plusMinutes(30), true, NOW_ODT, null, NOW_ODT, null, NOW_ODT, null)));
        given(userMapper.findById(8L)).willReturn(Optional.empty());

        UserDetailResponse detail = service.detail(7L);

        assertThat(detail.loginId()).isEqualTo("user07");
        assertThat(detail.failedLoginCount()).isEqualTo(5);
        assertThat(detail.toString()).doesNotContain("secret-hash");
        assertThatThrownBy(() -> service.detail(8L)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
    }
}
