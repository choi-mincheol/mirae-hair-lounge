package com.hairlounge.mirae.domain.user.mapper;

import com.hairlounge.mirae.domain.user.domain.AppUser;
import org.apache.ibatis.annotations.Mapper;

import java.util.Optional;

/**
 * 사용자(app_user) MyBatis Mapper. (T01-01, SQL: resources/mapper/user/UserMapper.xml, 명세: docs/tables/app_user.md)
 *
 * <p>지금은 등록·단건 조회만 둔다. 실패 횟수·잠금·최종 로그인 갱신(T01-03), 목록·수정(T02) 등은
 * 해당 기능을 만드는 task 에서 추가한다. (한 번에 한 기능)</p>
 */
@Mapper
public interface UserMapper {

    /**
     * 사용자를 등록한다. 등록 후 {@code param.getUserId()} 에 생성된 ID 가 채워진다.
     *
     * @return 등록된 행 수 (1)
     * @throws org.springframework.dao.DuplicateKeyException 아이디가 이미 있을 때 (→ 공통 409 처리)
     * @throws org.springframework.dao.DataIntegrityViolationException 아이디 형식·역할 값이 DB 제약에 맞지 않을 때
     */
    int insert(UserInsertParam param);

    /** 사용자 ID 로 조회한다. 없으면 빈 Optional. */
    Optional<AppUser> findById(long userId);

    /**
     * 로그인 아이디로 조회한다. 없으면 빈 Optional. (로그인 처리 T01-03 에서 사용)
     * 아이디는 DB 에 소문자로만 저장되므로, 호출하는 쪽에서 입력값을 그대로 넘긴다. (대문자 입력은 조회되지 않음)
     */
    Optional<AppUser> findByLoginId(String loginId);
}
