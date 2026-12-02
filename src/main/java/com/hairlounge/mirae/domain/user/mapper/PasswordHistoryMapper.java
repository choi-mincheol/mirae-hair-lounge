package com.hairlounge.mirae.domain.user.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 비밀번호 이력(password_history) Mapper. (T01-06, SQL: resources/mapper/user/PasswordHistoryMapper.xml, 명세: docs/tables/password_history.md)
 *
 * <p>직전 비밀번호 재사용 금지(ISMS A-7)를 위해 사용자당 최근 2개의 과거 비밀번호 해시만 보관한다.</p>
 */
@Mapper
public interface PasswordHistoryMapper {

    /**
     * 과거 비밀번호 해시를 이력에 넣는다.
     *
     * @param createdAt 그 비밀번호를 쓰기 시작한 시각 (모르면 지금)
     */
    int insert(@Param("userId") long userId, @Param("passwordHash") String passwordHash,
               @Param("createdAt") OffsetDateTime createdAt);

    /** 최근 이력 해시를 최신순으로 limit 개 조회한다. */
    List<String> findRecentHashes(@Param("userId") long userId, @Param("limit") int limit);

    /** 최신 keep 개만 남기고 오래된 이력을 지운다. @return 지운 행 수 */
    int deleteOlderThan(@Param("userId") long userId, @Param("keep") int keep);
}
