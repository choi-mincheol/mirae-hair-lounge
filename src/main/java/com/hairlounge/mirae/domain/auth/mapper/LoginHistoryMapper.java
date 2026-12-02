package com.hairlounge.mirae.domain.auth.mapper;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 접속기록(login_history) Mapper. (T01-08 — F-AUTH-08, ISMS L-1, SQL: resources/mapper/auth/LoginHistoryMapper.xml,
 * 명세: docs/tables/login_history.md)
 *
 * <p>앱 DB 계정은 이 테이블에 <b>조회·등록만</b> 할 수 있다 (수정·삭제 권한 회수, ISMS L-3). 조회 화면은 T08-02.</p>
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
}
