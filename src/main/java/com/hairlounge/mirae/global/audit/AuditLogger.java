package com.hairlounge.mirae.global.audit;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * 감사 로그 기록기 — 중요 행위를 audit_log 에 남긴다. (T08-01 — F-SYS-01, ISMS L-2, 명세: docs/tables/audit_log.md)
 *
 * <p><b>두 가지 방식</b> (2026-12-08 사용자 결정 2)</p>
 * <ul>
 *   <li>{@link #record} — <b>업무와 같은 트랜잭션</b>(변경 작업). 기록이 실패하면 예외가 그대로 올라가 업무도 취소되고,
 *       업무가 실패하면 기록도 남지 않는다 → 기록 없는 변경이 생기지 않는다. 트랜잭션 밖에서 부르면 바로 실패한다(MANDATORY) —
 *       로그인 세션 삭제(별도 트랜잭션으로 바로 커밋)처럼 되돌릴 수 없는 작업보다 <b>먼저</b> 부른다</li>
 *   <li>{@link #recordSeparately} — <b>별도 트랜잭션</b>(개인정보 원문 조회). 조회는 읽기 전용 트랜잭션이라 같은 트랜잭션에 쓸 수 없다.
 *       기록이 실패하면 예외가 올라가 호출한 쪽이 원문을 돌려주지 않는다 (기록 없는 열람 방지)</li>
 * </ul>
 *
 * <p>요청 IP 는 접속기록과 같이 {@code getRemoteAddr()} (개인 PC 단독 운영 — 위조 가능한 X-Forwarded-For 미사용), 요청 밖이면 null.
 * 상세는 {@link AuditChanges} 로만 만든다 (비밀 값 이름 차단, 개인정보 마스킹 도우미).</p>
 */
@Component
public class AuditLogger {

    /** client_ip 칸 길이 (IPv6 최대 45자) */
    static final int CLIENT_IP_MAX = 45;

    private final AuditLogMapper mapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate requiresNew;

    public AuditLogger(AuditLogMapper mapper, ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 업무와 같은 트랜잭션으로 기록한다 (변경 작업용).
     *
     * @param actorId  행위자 ID
     * @param targetId 대상 ID (없으면 null)
     * @param detail   상세 (없으면 null)
     * @throws org.springframework.transaction.IllegalTransactionStateException 트랜잭션 밖에서 부름
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(long actorId, AuditAction action, AuditTargetType targetType, Long targetId, AuditChanges detail) {
        mapper.insert(param(actorId, action, targetType, targetId, detail));
    }

    /**
     * 별도 트랜잭션으로 기록한다 (읽기 전용 조회 중 개인정보 원문 열람 기록용). 실패하면 예외 — 호출한 쪽은 원문을 주지 않는다.
     */
    public void recordSeparately(long actorId, AuditAction action, AuditTargetType targetType, Long targetId,
                                 AuditChanges detail) {
        AuditLogInsertParam param = param(actorId, action, targetType, targetId, detail);
        requiresNew.executeWithoutResult(status -> mapper.insert(param));
    }

    private AuditLogInsertParam param(long actorId, AuditAction action, AuditTargetType targetType, Long targetId,
                                      AuditChanges detail) {
        Map<String, Object> map = detail == null ? null : detail.toMap();
        String json = map == null ? null : objectMapper.writeValueAsString(map);
        return new AuditLogInsertParam(actorId, action, targetType, targetId, json, clientIp());
    }

    /** 지금 요청의 IP (요청 밖이면 null, 45자까지) */
    static String clientIp() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        String ip = request.getRemoteAddr();
        if (ip == null || ip.isBlank()) {
            return null;
        }
        return ip.length() > CLIENT_IP_MAX ? ip.substring(0, CLIENT_IP_MAX) : ip;
    }
}
