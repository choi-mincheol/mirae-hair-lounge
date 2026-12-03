package com.hairlounge.mirae.domain.inventory.api;

import com.hairlounge.mirae.domain.inventory.dto.InventoryValuationResponse;
import com.hairlounge.mirae.domain.inventory.service.InventoryQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.security.LoginUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 재고 금액 API — 매입가 기준, 관리자 전용. (T05-04, 명세: docs/menus/M06-inventory.md 2장)
 *
 * <p><b>권한</b>: {@code @PreAuthorize} + 서비스 재검사 (2026-12-03 사용자 결정 A안 — SecurityConfig 변경 없음).
 * 본문·입력값이 없는 조회라 "입력 검증이 권한보다 먼저" 문제(S-042)가 생기지 않는다.</p>
 */
@RestController
@RequestMapping("/api/v1/inventory-valuations")
public class InventoryValuationApiController {

    private final InventoryQueryService queryService;

    public InventoryValuationApiController(InventoryQueryService queryService) {
        this.queryService = queryService;
    }

    /** 현재 재고 금액 → 200 {totalValue, stockedSkuCount} / 403 관리자 아님 */
    @GetMapping("/current")
    @PreAuthorize("hasRole('ADMIN')")
    public InventoryValuationResponse current(@AuthenticationPrincipal LoginUser actor) {
        return queryService.valuation(actor.role() == UserRole.ADMIN);
    }
}
