package com.hairlounge.mirae.global.audit;

import org.apache.ibatis.annotations.Mapper;

/**
 * 감사 로그 SQL (mapper/audit/AuditLogMapper.xml) — T08-01 등록. 조회는 T08-02.
 * 앱 계정은 INSERT·SELECT 만 가능하다 (UPDATE·DELETE 권한 회수 — ISMS L-3).
 */
@Mapper
public interface AuditLogMapper {

    /** 감사 로그 한 줄을 남긴다 */
    int insert(AuditLogInsertParam param);
}
