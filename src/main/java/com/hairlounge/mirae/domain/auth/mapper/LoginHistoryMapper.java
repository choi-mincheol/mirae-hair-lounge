package com.hairlounge.mirae.domain.auth.mapper;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import org.apache.ibatis.annotations.Mapper;
import com.hairlounge.mirae.domain.auth.dto.RepeatedLoginFailureResponse;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 접속기록(login_history) Mapper. (T01-08 — F-AUTH-08, ISMS L-1, SQL: resources/mapper/auth/LoginHistoryMapper.xml,
 * 명세: docs/tables/login_history.md)
 *
 * <p>앱 DB 계정은 이 테이블에 <b>조회·등록만</b> 할 수 있다 (수정·삭제 권한 회수, ISMS L-3). 조회(관리자 화면)는 T08-02b.</p>
 */
@Mapper
public interface LoginHistoryMapper {

    /**
     * 접속기록 1건을 남긴다. 발생 일시는 DB 기본값(now()).
     *
     * @param userId     사용자 ID (없는 아이디로 시도하면 null)
     * @param loginId    입력된 아이디 (50자 이하로 잘라서 전달)
     * @param failReason 실패 사유 (실패가 아니면 null)
     * @param clientIp   접속 IP (45자 이하)
     * @param userAgent  브라우저 정보 (300자 이하, 없으면 null)
     */
    int insert(@Param("userId") Long userId, @Param("loginId") String loginId,
               @Param("eventType") LoginEventType eventType, @Param("failReason") LoginFailReason failReason,
               @Param("clientIp") String clientIp, @Param("userAgent") String userAgent);

    /** 조회 한 페이지 — 최신순 고정 (발생 일시 내림차순, 같으면 ID 내림차순), 사용자의 지금 이름 함께 (T08-02b) */
    List<LoginHistoryRow> search(@Param("cond") LoginHistorySearchCondition cond, @Param("limit") int limit,
                                 @Param("offset") long offset);

    /** 조건에 맞는 접속기록 수 (T08-02b) */
    long count(@Param("cond") LoginHistorySearchCondition cond);

    /**
     * 기간 안에 로그인 실패가 {@code threshold} 회 이상인 아이디 (입력된 아이디별, 실패 많은 순 → 마지막 실패 늦은 순) — T08-02b.
     * 아이디는 원문이므로 서비스가 마스킹한다.
     */
    List<RepeatedLoginFailureResponse> repeatedFailures(@Param("fromInclusive") OffsetDateTime fromInclusive,
                                                        @Param("toExclusive") OffsetDateTime toExclusive,
                                                        @Param("threshold") int threshold, @Param("limit") int limit);
}
