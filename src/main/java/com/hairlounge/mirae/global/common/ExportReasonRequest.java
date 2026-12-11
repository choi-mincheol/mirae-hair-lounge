package com.hairlounge.mirae.global.common;

import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 다운로드 요청의 사유 묶음 — T09-04 공통 (판매·상품·거래처 다운로드 요청 본문의 {@code reason}).
 *
 * @param type 사유 (필수)
 * @param text 직접 입력 — {@link DownloadReason#OTHER} 일 때 필수, 50자 이하 (다른 사유면 무시)
 */
public record ExportReasonRequest(
        @NotNull(message = "다운로드 사유를 골라 주세요.") DownloadReason type,
        @Size(max = 50, message = "사유는 50자 이하로 입력해 주세요.") String text) {

    /** "기타" 인데 직접 입력이 비었으면 400 (field {@code reason.text}) */
    public void check() {
        if (type == DownloadReason.OTHER && (text == null || text.isBlank())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("reason.text", "기타 사유를 입력해 주세요.")));
        }
    }

    /** 감사 로그에 남길 사유 글 — "세무 신고" / "기타: 입력 내용" */
    public String describe() {
        return type == DownloadReason.OTHER ? type.label() + ": " + text.strip() : type.label();
    }

    /**
     * 다운로드 감사 로그 상세 — {@code {format, reason, conditions, rowCount}}.
     *
     * @param conditions 내려받은 조건 (null 값은 빼고 넣는다 — 무엇을 받았는지 나중에 알 수 있게)
     * @param rowCount   파일의 줄 수 (머리줄 제외)
     */
    public AuditChanges auditDetail(Map<String, Object> conditions, int rowCount) {
        Map<String, Object> present = new LinkedHashMap<>();
        conditions.forEach((key, value) -> {
            if (value != null && !(value instanceof String s && s.isBlank())) {
                present.put(key, value instanceof Enum<?> e ? e.name() : value.toString());
            }
        });
        return AuditChanges.create()
                .value("format", "CSV")
                .value("reason", describe())
                .value("conditions", present)
                .value("rowCount", rowCount);
    }
}
