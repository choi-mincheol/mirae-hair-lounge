package com.hairlounge.mirae.domain.user.mapper;

import com.hairlounge.mirae.domain.user.domain.AppUser;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.domain.UserSortColumn;
import com.hairlounge.mirae.domain.user.dto.UserSummaryResponse;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.Sort;
import java.util.List;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import org.apache.ibatis.annotations.Mapper;

import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * 사용자(app_user) MyBatis Mapper. (T01-01, SQL: resources/mapper/user/UserMapper.xml, 명세: docs/tables/app_user.md)
 *
 * <p>등록·단건 조회(T01-01), 로그인 실패·잠금·성공 기록(T01-03). 목록·수정(T02) 등은 해당 task 에서 추가한다.</p>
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

    /**
     * 로그인 실패를 기록한다. (T01-03, ISMS A-4)
     *
     * <p>실패 횟수를 <b>DB 안에서 1 증가</b>시키고, 증가한 값이 한도에 도달하면 같은 문장에서 잠근다(status=LOCKED, locked_until).
     * 읽고-더하고-쓰는 방식이 아니라 한 문장으로 처리하므로, 동시에 여러 번 틀려도 횟수가 빠지지 않는다.</p>
     *
     * @param maxAttempts 잠금 한도 (5)
     * @param lockedUntil 잠글 경우의 해제 예정 시각 (now + 30분)
     * @param now         수정 일시
     * @return 갱신된 행 수
     */
    int recordLoginFailure(@Param("userId") long userId, @Param("maxAttempts") int maxAttempts,
                           @Param("lockedUntil") OffsetDateTime lockedUntil, @Param("now") OffsetDateTime now);

    /**
     * 잠금 시간이 지난 계정의 잠금을 푼다. (status=ACTIVE, 실패 횟수 0) — 잠금 시간이 남아 있으면 바꾸지 않는다.
     * 잠금이 풀린 뒤에는 실패 횟수를 처음부터 다시 센다.
     *
     * @return 갱신된 행 수 (풀렸으면 1, 아직 잠금 중이거나 잠긴 계정이 아니면 0)
     */
    int releaseExpiredLock(@Param("userId") long userId, @Param("now") OffsetDateTime now);

    /**
     * 역할별 사용자 수 (상태 무관 — 잠김·비활성 포함). (T01-07)
     * 초기 관리자 생성 여부 판단에 쓴다: 관리자 기록이 하나라도 있으면 환경변수로 관리자를 새로 만들지 않는다.
     */
    long countByRole(@Param("role") UserRole role);

    /**
     * 비밀번호를 바꾼다. (T01-06) 비밀번호 변경 시각 갱신, "비밀번호 변경 필요" 해제.
     *
     * @param passwordHash 새 비밀번호 BCrypt 해시
     * @param updatedBy    변경한 사용자 ID (본인)
     */
    int updatePassword(@Param("userId") long userId, @Param("passwordHash") String passwordHash,
                       @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /** 로그인 성공을 기록한다. 실패 횟수 0, 잠금 해제, 최근 로그인 시각 갱신. */
    int recordLoginSuccess(@Param("userId") long userId, @Param("now") OffsetDateTime now);

    /**
     * 사용자 목록을 조회한다. (T02-01) 비밀번호 해시는 읽지 않는다.
     *
     * @param sort   정렬 (허용 목록 enum — XML 에서 컬럼명으로 바꾼다). 같은 값이면 사용자 ID 순
     * @param limit  가져올 행 수 (페이지 크기)
     * @param offset 건너뛸 행 수 ({@link PageRequest#offset()})
     */
    List<UserSummaryResponse> search(@Param("cond") UserSearchCondition condition, @Param("sort") Sort<UserSortColumn> sort,
                                     @Param("limit") int limit, @Param("offset") long offset);

    /** 목록 조회 조건에 맞는 전체 건수 (T02-01) */
    long count(@Param("cond") UserSearchCondition condition);

    /**
     * 비활성이 아닌 관리자 행을 사용자 ID 순으로 잠그고 ID 를 돌려준다. (T02-02 — "마지막 관리자" 확인용)
     *
     * <p>두 관리자가 동시에 서로를 강등하는 경쟁을 막는다: 먼저 온 트랜잭션이 끝날 때까지 다음 트랜잭션은 기다렸다가
     * 바뀐 결과로 다시 센다. 항상 같은 순서(user_id)로 잠가 교착 상태를 피한다.</p>
     */
    List<Long> lockActiveAdmins();

    /**
     * 관리자가 사용자 정보를 바꾼다. (T02-02) null 인 항목은 그대로 둔다.
     *
     * @param clearLock true 면 실패 횟수 0·잠금 해제 시각 비움 (잠금 해제·재활성화)
     */
    int updateByAdmin(@Param("userId") long userId, @Param("userName") String userName, @Param("role") UserRole role,
                      @Param("status") UserStatus status, @Param("clearLock") boolean clearLock,
                      @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /**
     * 관리자가 비밀번호를 초기화한다. (T02-02) 임시 비밀번호 해시 저장, 첫 로그인 변경 강제, 실패 횟수 0,
     * 잠긴 계정은 잠금 해제(비활성 계정은 그대로).
     */
    int resetPasswordByAdmin(@Param("userId") long userId, @Param("passwordHash") String passwordHash,
                             @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);
}
