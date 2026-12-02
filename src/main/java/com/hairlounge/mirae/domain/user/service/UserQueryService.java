package com.hairlounge.mirae.domain.user.service;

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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 사용자 조회 (관리자). (T02-01 — F-USER-01, 설계: docs/menus/M02-user.md)
 *
 * <p>비밀번호 해시는 어떤 응답에도 담지 않는다 — 목록은 해시를 읽지 않는 전용 조회, 상세는 응답 변환에서 뺀다.</p>
 */
@Service
@Transactional(readOnly = true)
public class UserQueryService {

    /** 기본 정렬: 최근 등록순 */
    static final Sort<UserSortColumn> DEFAULT_SORT = new Sort<>(UserSortColumn.CREATED_AT, SortDirection.DESC);

    private final UserMapper userMapper;
    private final Clock clock;

    public UserQueryService(UserMapper userMapper, Clock clock) {
        this.userMapper = userMapper;
        this.clock = clock;
    }

    /**
     * 사용자 목록을 조회한다.
     *
     * @param keyword      아이디·이름 검색어 (부분 일치, 대소문자 무시, 없으면 전체)
     * @param inactiveDays 이 일수 이상 접속하지 않은 계정만 (없으면 전체) — 90일 미접속 점검용 (ISMS A-12)
     * @param sort         {@code 컬럼,asc|desc} (허용: loginId, userName, lastLoginAt, createdAt), 없으면 최근 등록순
     * @throws BusinessException 400 허용되지 않은 정렬
     */
    public PageResponse<UserSummaryResponse> search(String keyword, UserRole role, UserStatus status, Integer inactiveDays,
                                                    PageRequest page, String sort) {
        Sort<UserSortColumn> order = Sort.parse(sort, UserSortColumn.class, DEFAULT_SORT);
        OffsetDateTime inactiveBefore = inactiveDays == null ? null : OffsetDateTime.now(clock).minusDays(inactiveDays);
        UserSearchCondition condition = new UserSearchCondition(toLikePattern(keyword), role, status, inactiveBefore);

        long total = userMapper.count(condition);
        List<UserSummaryResponse> content = total == 0 ? List.of()
                : userMapper.search(condition, order, page.size(), page.offset());
        return PageResponse.of(content, page, total);
    }

    /**
     * 사용자 상세를 조회한다.
     *
     * @throws BusinessException 404 {@code USER_NOT_FOUND}
     */
    public UserDetailResponse detail(long userId) {
        return userMapper.findById(userId)
                .map(UserDetailResponse::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }

    /**
     * 검색어를 LIKE 패턴용으로 바꾼다 — {@code \ % _} 를 이스케이프해 글자 그대로 찾게 한다.
     * (예: "a_b" 가 "axb" 와 일치하지 않게). 비어 있으면 null(조건 없음).
     */
    static String toLikePattern(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
