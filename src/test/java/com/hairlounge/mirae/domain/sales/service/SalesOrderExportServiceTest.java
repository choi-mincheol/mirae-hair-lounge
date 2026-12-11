package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderSortColumn;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderExportRequest;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderExportRow;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderSearchCondition;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.common.CsvFile;
import com.hairlounge.mirae.global.common.DownloadReason;
import com.hairlounge.mirae.global.common.ExportReasonRequest;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link SalesOrderExportService} 단위 테스트 — 입력 검사(사유·기간·정렬), 2만 줄 한도, 감사 로그(내용·실패 시 파일 없음), CSV 내용. (T09-04)
 */
class SalesOrderExportServiceTest {

    private final SalesOrderMapper mapper = mock(SalesOrderMapper.class);
    private final AuditLogger auditLogger = mock(AuditLogger.class);
    private final SalesOrderExportService service = new SalesOrderExportService(mapper, auditLogger);

    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 11);

    @Test
    @DisplayName("내려받기: 목록과 같은 조건(검색어 이스케이프)·정렬로 2만+1 줄을 묻고, 감사 로그(DOWNLOAD·SALES_ORDER·대상 없음, 사유·조건·줄 수)를 남긴 뒤 CSV — "
            + "상태 한글, 사업자번호 하이픈, 금액 숫자, 일시 한국 시각, 파일 이름 판매목록_시작-끝.csv")
    void export() {
        OffsetDateTime confirmedUtc = OffsetDateTime.of(2026, 12, 5, 15, 30, 0, 0, ZoneOffset.UTC);   // 한국 12/6 00:30
        given(mapper.exportRows(any(), any(), anyInt())).willReturn(List.of(
                new SalesOrderExportRow(LocalDate.of(2026, 12, 5), "SO-20261205-0001", SalesOrderStatus.CONFIRMED, "C-0007",
                        "=봄, 헤어", "1234567890", 2, new BigDecimal("20000"), new BigDecimal("2000"), new BigDecimal("22000"),
                        confirmedUtc, null),
                new SalesOrderExportRow(LocalDate.of(2026, 12, 1), "SO-20261201-0001", SalesOrderStatus.DRAFT, "C-0008",
                        "여름", null, 1, new BigDecimal("10000"), new BigDecimal("1000"), new BigDecimal("11000"), null, null)));

        CsvFile file = service.export(3L, request("50%_봄", 7L, SalesOrderStatus.CONFIRMED, FROM, TO, "totalAmount,asc",
                new ExportReasonRequest(DownloadReason.TAX_REPORT, null)));

        ArgumentCaptor<SalesOrderSearchCondition> cond = ArgumentCaptor.forClass(SalesOrderSearchCondition.class);
        verify(mapper).exportRows(cond.capture(), eq(new Sort<>(SalesOrderSortColumn.TOTAL_AMOUNT, SortDirection.ASC)),
                eq(SalesOrderExportService.MAX_ROWS + 1));
        assertThat(cond.getValue()).isEqualTo(new SalesOrderSearchCondition("50\\%\\_봄", 7L, SalesOrderStatus.CONFIRMED, FROM, TO));

        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).recordSeparately(eq(3L), eq(AuditAction.DOWNLOAD), eq(AuditTargetType.SALES_ORDER), isNull(), detail.capture());
        Map<String, Object> map = detail.getValue().toMap();
        assertThat(map).containsEntry("format", "CSV").containsEntry("reason", "세무 신고").containsEntry("rowCount", 2);
        assertThat(map.get("conditions")).isEqualTo(Map.of("from", "2026-12-01", "to", "2026-12-11", "keyword", "50%_봄",
                "customerId", "7", "status", "CONFIRMED"));

        assertThat(file.fileName()).isEqualTo("판매목록_20261201-20261211.csv");
        assertThat(file.rowCount()).isEqualTo(2);
        String text = new String(file.content(), StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿판매일,판매번호,상태,거래처 코드,상호,사업자번호,품목 수,공급가액,세액,합계,확정 일시,취소 일시\r\n");
        assertThat(text).contains("2026-12-05,SO-20261205-0001,확정,C-0007,\"'=봄, 헤어\",123-45-67890,2,20000,2000,22000,2026-12-06 00:30,\r\n");
        assertThat(text).endsWith("2026-12-01,SO-20261201-0001,임시 저장,C-0008,여름,,1,10000,1000,11000,,\r\n");
    }

    @Test
    @DisplayName("기본 정렬(판매일 최신순), 빈 결과도 머리줄만 있는 파일 + 감사 로그 rowCount 0, 기타 사유는 \"기타: 입력\"")
    void emptyAndDefaults() {
        given(mapper.exportRows(any(), any(), anyInt())).willReturn(List.of());

        CsvFile file = service.export(3L, request(null, null, null, FROM, TO, null, new ExportReasonRequest(DownloadReason.OTHER, " 거래처 요청 ")));

        verify(mapper).exportRows(any(), eq(SalesOrderQueryService.DEFAULT_SORT), anyInt());
        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).recordSeparately(anyLong(), any(), any(), any(), detail.capture());
        assertThat(detail.getValue().toMap()).containsEntry("reason", "기타: 거래처 요청").containsEntry("rowCount", 0);
        assertThat(file.rowCount()).isZero();
        assertThat(new String(file.content(), StandardCharsets.UTF_8)).hasLineCount(1);
    }

    @Test
    @DisplayName("400 (조회·기록 없음): 기타 사유 비어 있음(reason.text), 기간 없음(from/to), 시작일 > 종료일(from), 1년 초과(to), 허용 외 정렬")
    void invalidInputs() {
        ExportReasonRequest tax = new ExportReasonRequest(DownloadReason.TAX_REPORT, null);
        assertInvalid(request(null, null, null, FROM, TO, null, new ExportReasonRequest(DownloadReason.OTHER, " ")), "reason.text");
        assertInvalid(request(null, null, null, null, TO, null, tax), "from");
        assertInvalid(request(null, null, null, FROM, null, null, tax), "to");
        assertInvalid(request(null, null, null, null, null, null, tax), "from");
        assertInvalid(request(null, null, null, TO, FROM, null, tax), "from");
        assertInvalid(request(null, null, null, FROM, FROM.plusYears(1).plusDays(1), null, tax), "to");
        assertThatThrownBy(() -> service.export(3L, request(null, null, null, FROM, TO, "memo,asc", tax)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        verifyNoInteractions(mapper, auditLogger);
    }

    @Test
    @DisplayName("2만 줄은 허용, 2만 1줄이면 400(from, \"기간을 줄여 주세요\") — 감사 로그를 남기지 않는다")
    void rowLimit() {
        SalesOrderExportRow row = new SalesOrderExportRow(FROM, "SO-1", SalesOrderStatus.CONFIRMED, "C-1", "봄", null, 1,
                BigDecimal.TEN, BigDecimal.ONE, BigDecimal.valueOf(11), null, null);
        given(mapper.exportRows(any(), any(), anyInt())).willReturn(new ArrayList<>(Collections.nCopies(SalesOrderExportService.MAX_ROWS + 1, row)));
        ExportReasonRequest backup = new ExportReasonRequest(DownloadReason.BACKUP, null);

        assertThatThrownBy(() -> service.export(3L, request(null, null, null, FROM, TO, null, backup)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("from");
                    assertThat(e.getErrors().getFirst().reason()).contains("20,000건").contains("기간을 줄여");
                });
        verifyNoInteractions(auditLogger);

        given(mapper.exportRows(any(), any(), anyInt())).willReturn(Collections.nCopies(SalesOrderExportService.MAX_ROWS, row));
        assertThat(service.export(3L, request(null, null, null, FROM, TO, null, backup)).rowCount()).isEqualTo(20_000);
    }

    @Test
    @DisplayName("감사 로그 기록이 실패하면 예외가 그대로 나가 파일을 주지 않는다 (ISMS P-3)")
    void auditFailure() {
        given(mapper.exportRows(any(), any(), anyInt())).willReturn(List.of());
        willThrow(new IllegalStateException("audit down")).given(auditLogger).recordSeparately(anyLong(), any(), any(), any(), any());

        assertThatThrownBy(() -> service.export(3L, request(null, null, null, FROM, TO, null,
                new ExportReasonRequest(DownloadReason.BACKUP, null))))
                .isInstanceOf(IllegalStateException.class).hasMessage("audit down");
    }

    @Test
    @DisplayName("일시는 한국 시각 yyyy-MM-dd HH:mm, 없으면 빈칸")
    void dateTime() {
        assertThat(SalesOrderExportService.dateTime(OffsetDateTime.of(2026, 12, 31, 15, 0, 0, 0, ZoneOffset.UTC))).isEqualTo("2027-01-01 00:00");
        assertThat(SalesOrderExportService.dateTime(null)).isNull();
    }

    private void assertInvalid(SalesOrderExportRequest request, String field) {
        assertThatThrownBy(() -> service.export(3L, request))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly(field);
                });
    }

    private static SalesOrderExportRequest request(String keyword, Long customerId, SalesOrderStatus status, LocalDate from, LocalDate to,
                                                   String sort, ExportReasonRequest reason) {
        return new SalesOrderExportRequest(keyword, customerId, status, from, to, sort, reason);
    }
}
