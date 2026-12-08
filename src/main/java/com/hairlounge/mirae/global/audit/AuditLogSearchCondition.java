package com.hairlounge.mirae.global.audit;

import java.time.OffsetDateTime;

/**
 * 감사 로그 조회 조건 (Mapper 전달용) — T08-02. 서비스가 정리한 값만 담는다.
 *
 * @param fromInclusive 시작 시각 (포함 — 시작일 00:00 한국 시간)
 * @param toExclusive   끝 시각 (미포함 — 종료일 다음 날 00:00 한국 시간)
 * @param loginId       행위자 아이디 스냅샷과 정확히 일치 (없으면 null)
 * @param action        행위 (없으면 null)
 * @param targetType    대상 종류 (없으면 null)
 * @param targetId      대상 ID (없으면 null)
 */
public record AuditLogSearchCondition(OffsetDateTime fromInclusive, OffsetDateTime toExclusive, String loginId,
                                      AuditAction action, AuditTargetType targetType, Long targetId) {
}
