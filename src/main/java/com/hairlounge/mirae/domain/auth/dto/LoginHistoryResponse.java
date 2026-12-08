package com.hairlounge.mirae.domain.auth.dto;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;

import java.time.OffsetDateTime;

/**
 * 접속기록 조회 응답 한 줄 — T08-02b (F-SYS-03, 관리자 전용). 수정·삭제 기능은 없다.
 *
 * @param loginId    입력된 아이디 — <b>등록된 계정이 아니면 가린 값</b>({@code pa****}, 비밀번호를 잘못 넣었을 수 있음)
 * @param registered 등록된 계정의 기록인지 (user_id 있음)
 * @param userName   사용자의 지금 이름 (없으면 null)
 * @param failReason 실패 사유 — 관리자 화면에만 (사용자 로그인 응답에는 나가지 않음)
 */
public record LoginHistoryResponse(long historyId, OffsetDateTime createdAt, Long userId, String loginId, boolean registered,
                                   String userName, LoginEventType eventType, LoginFailReason failReason, String clientIp,
                                   String userAgent) {
}
