package com.hairlounge.mirae.domain.customer.api;

import com.hairlounge.mirae.domain.customer.dto.CustomerExportRequest;
import com.hairlounge.mirae.domain.customer.service.CustomerExportService;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 거래처 목록 CSV 다운로드 API — T09-04b (설계: docs/menus/M04-customer.md F-CUS-06, 공통 규칙 M09 1.4).
 *
 * <p>주소가 {@code /api/v1/customers/**} 밖이라 거래처 비활성·삭제 규칙(ADMIN)에 걸리지 않는다 — <b>로그인 사용자 누구나</b>
 * (2026-12-11 결정 2, SecurityConfig 변경 없음). 개인정보는 마스킹한 값만.</p>
 */
@RestController
public class CustomerExportApiController {

    private final CustomerExportService exportService;

    public CustomerExportApiController(CustomerExportService exportService) {
        this.exportService = exportService;
    }

    /** 거래처 목록 CSV → 200 {@code text/csv} 첨부 파일 / 400 입력 오류 */
    @PostMapping("/api/v1/customer-exports")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal LoginUser actor,
                                         @Valid @RequestBody CustomerExportRequest request) {
        return exportService.export(actor.userId(), request).toResponse();
    }
}
