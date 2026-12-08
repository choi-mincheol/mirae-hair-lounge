package com.hairlounge.mirae.global.audit;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 감사 로그 SQL (mapper/audit/AuditLogMapper.xml) — T08-01 등록, T08-02 조회 (최신순 고정).
 * 앱 계정은 INSERT·SELECT 만 가능하다 (UPDATE·DELETE 권한 회수 — ISMS L-3).
 */
@Mapper
public interface AuditLogMapper {

    /** 감사 로그 한 줄을 남긴다 */
    int insert(AuditLogInsertParam param);

    /** 조회 한 페이지 — 최신순 고정 (발생 일시 내림차순, 같으면 ID 내림차순). 행위자의 지금 이름을 함께 (T08-02) */
    List<AuditLogRow> search(@Param("cond") AuditLogSearchCondition cond, @Param("limit") int limit, @Param("offset") long offset);

    /** 조건에 맞는 감사 로그 수 (T08-02) */
    long count(@Param("cond") AuditLogSearchCondition cond);
}
