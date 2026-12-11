package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.sales.dto.SalesOrderExportRequest;
import com.hairlounge.mirae.domain.sales.service.SalesOrderExportService;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 판매 목록 CSV 다운로드 API — T09-04 (설계: docs/menus/M05-sales.md F-SAL-08, 공통 규칙 M09 1.2).
 *
 * <p><b>POST</b> 인 이유: 다운로드마다 감사 로그를 남기는(서버 상태를 바꾸는) 요청이고, 사유가 주소·접속 로그에 남지 않으며,
 * CSRF 보호를 받는다 (2026-12-11 사용자 결정 7). 응답은 파일 본문이라 201 이 아닌 200.</p>
 * <p><b>권한</b>: 로그인 사용자 누구나 — 기본 "로그인 필요" 규칙 (SecurityConfig 변경 없음).</p>
 */
@RestController
public class SalesOrderExportApiController {

    private final SalesOrderExportService exportService;

    public SalesOrderExportApiController(SalesOrderExportService exportService) {
        this.exportService = exportService;
    }

    /** 판매 목록 CSV → 200 {@code text/csv} 첨부 파일 / 400 입력 오류(ProblemDetail) */
    @PostMapping("/api/v1/sales-order-exports")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal LoginUser actor,
                                         @Valid @RequestBody SalesOrderExportRequest request) {
        return exportService.export(actor.userId(), request).toResponse();
    }
}
