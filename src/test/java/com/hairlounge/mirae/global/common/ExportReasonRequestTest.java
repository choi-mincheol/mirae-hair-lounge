package com.hairlounge.mirae.global.common;

import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * {@link ExportReasonRequest} 테스트 — 기타 사유 필수, 감사 로그 사유 글·상세 모양. (T09-04)
 */
class ExportReasonRequestTest {

    @Test
    @DisplayName("기타 사유는 직접 입력 필수(null·공백 400 reason.text), 다른 사유는 입력 없어도 통과")
    void check() {
        for (String blank : new String[]{null, "", "   "}) {
            assertThatThrownBy(() -> new ExportReasonRequest(DownloadReason.OTHER, blank).check())
                    .isInstanceOfSatisfying(BusinessException.class, e -> {
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                        assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("reason.text");
                    });
        }
        assertThatNoException().isThrownBy(() -> new ExportReasonRequest(DownloadReason.TAX_REPORT, null).check());
        assertThatNoException().isThrownBy(() -> new ExportReasonRequest(DownloadReason.OTHER, "거래처 요청").check());
    }

    @Test
    @DisplayName("사유 글: 고른 사유의 한글 이름, 기타는 \"기타: 입력(앞뒤 공백 제거)\" — 기타가 아니면 입력은 무시")
    void describe() {
        assertThat(new ExportReasonRequest(DownloadReason.TAX_REPORT, "무시됨").describe()).isEqualTo("세무 신고");
        assertThat(new ExportReasonRequest(DownloadReason.BOOKKEEPING, null).describe()).isEqualTo("장부 정리·분석");
        assertThat(new ExportReasonRequest(DownloadReason.BACKUP, null).describe()).isEqualTo("백업");
        assertThat(new ExportReasonRequest(DownloadReason.OTHER, "  거래처 요청 ").describe()).isEqualTo("기타: 거래처 요청");
    }

    @Test
    @DisplayName("감사 로그 상세: {format CSV, reason, conditions(빈 값·null 제외, 날짜·enum 은 글자), rowCount}")
    void auditDetail() {
        Map<String, Object> conditions = new LinkedHashMap<>();
        conditions.put("from", LocalDate.of(2026, 12, 1));
        conditions.put("keyword", "  ");
        conditions.put("customerId", null);
        conditions.put("status", DownloadReason.BACKUP);
        conditions.put("categoryId", 3L);

        Map<String, Object> map = new ExportReasonRequest(DownloadReason.BACKUP, null).auditDetail(conditions, 42).toMap();

        assertThat(map).containsEntry("format", "CSV").containsEntry("reason", "백업").containsEntry("rowCount", 42);
        assertThat(map.get("conditions")).isEqualTo(Map.of("from", "2026-12-01", "status", "BACKUP", "categoryId", "3"));
        assertThat(map).doesNotContainKeys("target", "changes");
    }
}
