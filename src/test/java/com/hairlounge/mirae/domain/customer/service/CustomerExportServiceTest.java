package com.hairlounge.mirae.domain.customer.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerSortColumn;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerExportRequest;
import com.hairlounge.mirae.domain.customer.mapper.CustomerMapper;
import com.hairlounge.mirae.domain.customer.mapper.CustomerRow;
import com.hairlounge.mirae.domain.customer.mapper.CustomerSearchCondition;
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

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
 * {@link CustomerExportService} 단위 테스트 — 개인정보 마스킹(원문 없음)·주소·메모 제외, 목록 SQL 재사용, 감사 로그, 한도·입력 검사. (T09-04b)
 */
class CustomerExportServiceTest {

    private final CustomerMapper mapper = mock(CustomerMapper.class);
    private final AuditLogger auditLogger = mock(AuditLogger.class);
    private final CustomerExportService service = new CustomerExportService(mapper, auditLogger,
            Clock.fixed(Instant.parse("2026-12-10T16:00:00Z"), ZoneOffset.UTC));

    /** 등록 일시 UTC 12/1 15:30 = 한국 12/2 */
    private static final CustomerRow SPRING = new CustomerRow(7L, "C-0007", "헤어살롱 봄", "김미영", "01012345678", "0311234567",
            "1234567890", "12345", "경기도 수원시 비밀길 1", "101호", "수원", CustomerStatus.ACTIVE, "대표 개인 메모 010-9999-8888",
            OffsetDateTime.of(2026, 12, 1, 15, 30, 0, 0, ZoneOffset.UTC), OffsetDateTime.now());
    private static final CustomerRow EMPTY = new CustomerRow(8L, "C-0008", "+여름", null, null, null, null, null, null, null, null,
            CustomerStatus.INACTIVE, null, null, null);

    @Test
    @DisplayName("CSV: 대표자명·휴대폰은 마스킹한 값만(원문 없음), 매장 전화·사업자번호 하이픈, 주소·메모 없음, 상태 한글, 등록일 한국 날짜, 빈 값 빈칸, 수식 주입 방지")
    void maskedFile() {
        given(mapper.search(any(), any(), anyInt(), anyLong())).willReturn(List.of(SPRING, EMPTY));

        CsvFile file = service.export(3L, request(null, null, null, DownloadReason.BOOKKEEPING));

        String text = new String(file.content(), StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿거래처 코드,상호,대표자명,대표자 휴대폰,매장 전화,사업자번호,지역,상태,등록일\r\n");
        assertThat(text).contains("C-0007,헤어살롱 봄,김*영,010-****-5678,031-123-4567,123-45-67890,수원,거래중,2026-12-02\r\n");
        assertThat(text).endsWith("C-0008,'+여름,,,,,,거래중지,\r\n");
        assertThat(text).doesNotContain("김미영").doesNotContain("01012345678").doesNotContain("1234-5678")
                .doesNotContain("비밀길").doesNotContain("101호").doesNotContain("메모").doesNotContain("9999");
        assertThat(file.fileName()).isEqualTo("거래처목록_20261211.csv");
        assertThat(file.rowCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("목록 SQL 을 같은 조건(검색어 이스케이프·지역 앞뒤 공백 제거)·정렬로 한도+1 줄·0번째부터 부르고, 감사 로그 DOWNLOAD·CUSTOMER·사유·조건·줄 수")
    void conditionsAndAudit() {
        given(mapper.search(any(), any(), anyInt(), anyLong())).willReturn(List.of(SPRING));

        service.export(5L, new CustomerExportRequest("봄_", "  수원 ", CustomerStatus.ACTIVE, "salonName,desc",
                new ExportReasonRequest(DownloadReason.OTHER, "거래처 정리")));

        verify(mapper).search(eq(new CustomerSearchCondition("봄\\_", "수원", CustomerStatus.ACTIVE)),
                eq(new Sort<>(CustomerSortColumn.SALON_NAME, SortDirection.DESC)), eq(CustomerExportService.MAX_ROWS + 1), eq(0L));
        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).recordSeparately(eq(5L), eq(AuditAction.DOWNLOAD), eq(AuditTargetType.CUSTOMER), isNull(), detail.capture());
        Map<String, Object> map = detail.getValue().toMap();
        assertThat(map).containsEntry("reason", "기타: 거래처 정리").containsEntry("rowCount", 1);
        assertThat(map.get("conditions")).isEqualTo(Map.of("keyword", "봄_", "region", "수원", "status", "ACTIVE"));
    }

    @Test
    @DisplayName("기본 정렬 거래처 코드 오름차순, 빈 지역은 조건 없음 / 400: 기타 사유 비어 있음·허용 외 정렬(조회·기록 없음), 2만 1곳(keyword) / 기록 실패 시 파일 없음")
    void rules() {
        given(mapper.search(any(), any(), anyInt(), anyLong())).willReturn(List.of());
        service.export(3L, new CustomerExportRequest(null, " ", null, null, new ExportReasonRequest(DownloadReason.BACKUP, null)));
        verify(mapper).search(eq(new CustomerSearchCondition(null, null, null)), eq(CustomerQueryService.DEFAULT_SORT), anyInt(), anyLong());

        CustomerMapper fresh = mock(CustomerMapper.class);
        AuditLogger freshAudit = mock(AuditLogger.class);
        CustomerExportService other = new CustomerExportService(fresh, freshAudit, Clock.systemUTC());
        assertThatThrownBy(() -> other.export(3L, new CustomerExportRequest(null, null, null, null,
                new ExportReasonRequest(DownloadReason.OTHER, "")))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> other.export(3L, request(null, null, "ownerPhone,asc", DownloadReason.BACKUP)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(fresh, freshAudit);

        given(fresh.search(any(), any(), anyInt(), anyLong())).willReturn(Collections.nCopies(CustomerExportService.MAX_ROWS + 1, EMPTY));
        assertThatThrownBy(() -> other.export(3L, request(null, null, null, DownloadReason.BACKUP)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("keyword");
                });
        verifyNoInteractions(freshAudit);

        given(fresh.search(any(), any(), anyInt(), anyLong())).willReturn(List.of(SPRING));
        willThrow(new IllegalStateException("audit down")).given(freshAudit).recordSeparately(anyLong(), any(), any(), any(), any());
        assertThatThrownBy(() -> other.export(3L, request(null, null, null, DownloadReason.BACKUP))).isInstanceOf(IllegalStateException.class);
    }

    private static CustomerExportRequest request(String keyword, CustomerStatus status, String sort, DownloadReason reason) {
        return new CustomerExportRequest(keyword, null, status, sort, new ExportReasonRequest(reason, null));
    }
}
