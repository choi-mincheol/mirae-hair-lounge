package com.hairlounge.mirae.domain.product.api;

import com.hairlounge.mirae.domain.product.dto.ProductExportRequest;
import com.hairlounge.mirae.domain.product.service.ProductExportService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 상품 목록 CSV 다운로드 API — T09-04b (설계: docs/menus/M03-product.md F-PRD-08, 공통 규칙 M09 1.4).
 *
 * <p>주소가 {@code /api/v1/products/**} 밖이라 상품 메뉴 변경 요청 규칙(ADMIN)에 걸리지 않는다 — 다운로드는 조회와 같이
 * <b>로그인 사용자 누구나</b> (2026-12-11 결정 2, SecurityConfig 변경 없음). 매입가 칸은 관리자에게만.</p>
 */
@RestController
public class ProductExportApiController {

    private final ProductExportService exportService;

    public ProductExportApiController(ProductExportService exportService) {
        this.exportService = exportService;
    }

    /** 상품 목록 CSV → 200 {@code text/csv} 첨부 파일 / 400 입력 오류 */
    @PostMapping("/api/v1/product-exports")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal LoginUser actor,
                                         @Valid @RequestBody ProductExportRequest request) {
        return exportService.export(actor.userId(), request, actor.role() == UserRole.ADMIN).toResponse();
    }
}
