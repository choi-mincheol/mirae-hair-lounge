package com.hairlounge.mirae.global.audit;

import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 감사 로그 조회 (관리자 전용 — 컨트롤러 {@code @PreAuthorize} + URL 규칙). T08-02 — F-SYS-02, 설계: docs/menus/M09-system.md 1.2
 *
 * <p><b>기간 규칙</b> (2026-12-08 사용자 결정): 둘 다 비우면 <b>최근 7일</b>(오늘 포함), 한쪽만 주면 400,
 * 시작일 &gt; 종료일 400, <b>최대 3개월</b> 초과 400 (M09 시나리오 4). 날짜는 한국 시간으로 받아
 * [시작일 00:00, 종료일 다음 날 00:00) 시각 범위로 바꾼다 — DB 는 UTC.</p>
 *
 * <p>최신순 고정. 조회 자체는 감사 로그로 남기지 않는다 (상세는 기록할 때 이미 마스킹 — 2026-12-08 사용자 결정 5).</p>
 */
@Service
@Transactional(readOnly = true)
public class AuditLogQueryService {

    /** 기간을 비웠을 때 보여 줄 날 수 (오늘 포함) */
    static final int DEFAULT_DAYS = 7;
    /** 한 번에 조회할 수 있는 최대 개월 수 */
    static final int MAX_MONTHS = 3;

    private static final TypeReference<Map<String, Object>> DETAIL_TYPE = new TypeReference<>() {
    };

    private final AuditLogMapper mapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AuditLogQueryService(AuditLogMapper mapper, ObjectMapper objectMapper, Clock clock) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * 감사 로그 목록.
     *
     * @param from       시작일 (포함, 한국 날짜)
     * @param to         종료일 (포함)
     * @param loginId    행위자 아이디 — 앞뒤 공백 제거 후 정확히 일치 (공백뿐이면 조건 없음)
     * @param action     행위 (없으면 전체)
     * @param targetType 대상 종류 (없으면 전체)
     * @param targetId   대상 ID (없으면 전체)
     * @throws BusinessException 400 {@code INVALID_INPUT} — 한쪽 날짜만 / 시작일이 종료일보다 늦음 / 3개월 초과
     */
    public PageResponse<AuditLogResponse> search(LocalDate from, LocalDate to, String loginId, AuditAction action,
                                                 AuditTargetType targetType, Long targetId, PageRequest page) {
        LocalDate[] period = period(from, to);
        AuditLogSearchCondition condition = new AuditLogSearchCondition(BusinessTime.startOf(period[0]),
                BusinessTime.startOf(period[1].plusDays(1)), blankToNull(loginId), action, targetType, targetId);

        long total = mapper.count(condition);
        List<AuditLogResponse> content = total == 0 ? List.of()
                : mapper.search(condition, page.size(), page.offset()).stream().map(this::toResponse).toList();
        return PageResponse.of(content, page, total);
    }

    /** 기간 확정 — [시작일, 종료일] */
    private LocalDate[] period(LocalDate from, LocalDate to) {
        if (from == null && to == null) {
            LocalDate today = BusinessTime.today(clock);
            return new LocalDate[]{today.minusDays(DEFAULT_DAYS - 1), today};
        }
        if (from == null || to == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail(from == null ? "from" : "to", "시작일과 종료일을 함께 입력해 주세요.")));
        }
        if (from.isAfter(to)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("from", "시작일은 종료일보다 늦을 수 없습니다.")));
        }
        if (to.isAfter(from.plusMonths(MAX_MONTHS))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("to", "조회 기간은 최대 3개월입니다.")));
        }
        return new LocalDate[]{from, to};
    }

    private AuditLogResponse toResponse(AuditLogRow row) {
        Map<String, Object> detail = row.detail() == null ? null : objectMapper.readValue(row.detail(), DETAIL_TYPE);
        return new AuditLogResponse(row.auditId(), row.createdAt(), row.userId(), row.loginId(), row.userName(),
                row.action(), row.targetType(), row.targetId(), detail, row.clientIp());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
