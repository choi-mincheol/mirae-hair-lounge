package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.domain.ProductSortColumn;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.dto.ProductExportRequest;
import com.hairlounge.mirae.domain.product.mapper.ProductExportRow;
import com.hairlounge.mirae.domain.product.mapper.ProductMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductSearchCondition;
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
import java.time.Clock;
import java.time.Instant;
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
 * {@link ProductExportService} 단위 테스트 — 매입가 칸(관리자만), 옵션 줄 표시, 감사 로그, 한도·입력 검사. (T09-04b)
 */
class ProductExportServiceTest {

    private final ProductMapper mapper = mock(ProductMapper.class);
    private final AuditLogger auditLogger = mock(AuditLogger.class);
    // UTC 12/10 16:00 = 한국 12/11 01:00 → 파일 날짜 20261211
    private final ProductExportService service = new ProductExportService(mapper, auditLogger,
            Clock.fixed(Instant.parse("2026-12-10T16:00:00Z"), ZoneOffset.UTC));

    private static final ProductExportRow PERM = new ProductExportRow("파마약", "PRM-0001", "=파마약, 1제", "OO", "500ml", ProductUnit.BOTTLE,
            "PRM-0001-01", "7N", SkuStatus.STOPPED, new BigDecimal("12000"), new BigDecimal("7000"), 3);
    private static final ProductExportRow BASIC = new ProductExportRow("가위", "SCS-0001", "커트 가위", null, null, ProductUnit.EA,
            "SCS-0001", null, SkuStatus.ON_SALE, new BigDecimal("90000"), new BigDecimal("50000"), 0);
    private static final ProductExportRow NO_SKU = new ProductExportRow("가위", "SCS-0002", "옵션 없는 상품", null, null, ProductUnit.SET,
            null, null, null, null, null, null);

    @Test
    @DisplayName("일반 사용자: 매입가 칸 자체가 없다 — 단위·옵션 상태 한글, 기본 옵션 \"(기본)\", 옵션 없는 상품은 빈칸, 수식 주입 방지, 파일 상품목록_한국날짜.csv")
    void userFile() {
        given(mapper.exportRows(any(), any(), anyInt())).willReturn(List.of(PERM, BASIC, NO_SKU));

        CsvFile file = service.export(3L, request(null, null, null, null, DownloadReason.BOOKKEEPING), false);

        String text = new String(file.content(), StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿카테고리,상품코드,상품명,브랜드,규격,단위,옵션 코드,옵션명,옵션 상태,판매가,안전재고\r\n");
        assertThat(text).doesNotContain("매입가").doesNotContain("7000").doesNotContain("50000");
        assertThat(text).contains("파마약,PRM-0001,\"'=파마약, 1제\",OO,500ml,병,PRM-0001-01,7N,판매중지,12000,3\r\n");
        assertThat(text).contains("가위,SCS-0001,커트 가위,,,개,SCS-0001,(기본),판매중,90000,0\r\n");
        assertThat(text).endsWith("가위,SCS-0002,옵션 없는 상품,,,세트,,,,,\r\n");
        assertThat(file.fileName()).isEqualTo("상품목록_20261211.csv");
        assertThat(file.rowCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("관리자: 마지막에 매입가 칸 — 감사 로그 조건에 \"매입가 포함\" 표시 / 목록과 같은 조건(검색어 이스케이프)·정렬·한도+1")
    void adminFileAndAudit() {
        given(mapper.exportRows(any(), any(), anyInt())).willReturn(List.of(PERM, NO_SKU));

        CsvFile file = service.export(9L, request("50%", 4L, SkuStatus.ON_SALE, "productName,desc", DownloadReason.TAX_REPORT), true);

        String text = new String(file.content(), StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿카테고리,상품코드,상품명,브랜드,규격,단위,옵션 코드,옵션명,옵션 상태,판매가,안전재고,매입가\r\n");
        assertThat(text).contains(",판매중지,12000,3,7000\r\n").endsWith(",,,,,,\r\n");
        verify(mapper).exportRows(eq(new ProductSearchCondition("50\\%", 4L, SkuStatus.ON_SALE)),
                eq(new Sort<>(ProductSortColumn.PRODUCT_NAME, SortDirection.DESC)), eq(ProductExportService.MAX_ROWS + 1));
        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).recordSeparately(eq(9L), eq(AuditAction.DOWNLOAD), eq(AuditTargetType.PRODUCT), isNull(), detail.capture());
        Map<String, Object> map = detail.getValue().toMap();
        assertThat(map).containsEntry("reason", "세무 신고").containsEntry("rowCount", 2);
        assertThat(map.get("conditions")).isEqualTo(Map.of("keyword", "50%", "categoryId", "4", "status", "ON_SALE", "purchasePrice", "포함"));
    }

    @Test
    @DisplayName("일반 사용자 감사 로그 조건에는 매입가 표시가 없고, 조건이 없으면 빈 조건 / 기본 정렬 상품코드 오름차순")
    void userAuditDefaults() {
        given(mapper.exportRows(any(), any(), anyInt())).willReturn(List.of());

        service.export(3L, request(null, null, null, null, DownloadReason.BACKUP), false);

        verify(mapper).exportRows(any(), eq(ProductQueryService.DEFAULT_SORT), anyInt());
        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).recordSeparately(anyLong(), any(), any(), any(), detail.capture());
        assertThat(detail.getValue().toMap().get("conditions")).isEqualTo(Map.of());
    }

    @Test
    @DisplayName("400 (조회·기록 없음): 기타 사유 비어 있음, 허용 외 정렬 / 2만 1줄 400(keyword) — 기록 없음 / 기록 실패 시 파일 없음")
    void rulesAndFailures() {
        assertThatThrownBy(() -> service.export(3L, new ProductExportRequest(null, null, null, null,
                new ExportReasonRequest(DownloadReason.OTHER, null)), false)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.export(3L, request(null, null, null, "salePrice,asc", DownloadReason.BACKUP), false))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(mapper, auditLogger);

        given(mapper.exportRows(any(), any(), anyInt())).willReturn(Collections.nCopies(ProductExportService.MAX_ROWS + 1, BASIC));
        assertThatThrownBy(() -> service.export(3L, request(null, null, null, null, DownloadReason.BACKUP), false))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("keyword");
                });
        verifyNoInteractions(auditLogger);

        given(mapper.exportRows(any(), any(), anyInt())).willReturn(List.of(BASIC));
        willThrow(new IllegalStateException("audit down")).given(auditLogger).recordSeparately(anyLong(), any(), any(), any(), any());
        assertThatThrownBy(() -> service.export(3L, request(null, null, null, null, DownloadReason.BACKUP), true))
                .isInstanceOf(IllegalStateException.class);
    }

    private static ProductExportRequest request(String keyword, Long categoryId, SkuStatus status, String sort, DownloadReason reason) {
        return new ProductExportRequest(keyword, categoryId, status, sort, new ExportReasonRequest(reason, null));
    }
}
