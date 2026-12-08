package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.sales.dto.SalesOrderCreateRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.service.SalesOrderCommandService;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * 판매 API — 등록(임시 저장) (T06-01 — F-SAL-01). 목록·상세·수정·삭제는 T06-02, 확정·취소는 T06-03.
 * 명세: docs/menus/M05-sales.md 4장
 *
 * <p><b>권한</b>: 로그인 사용자 누구나 (보안 필터의 "로그인 필요" 기본 규칙 — SecurityConfig 변경 없음).
 * 본문 값에 따라 권한이 갈리지 않으므로 {@code @Valid} 로 입력 형식을 먼저 검증한다.</p>
 */
@RestController
@RequestMapping("/api/v1/sales-orders")
public class SalesOrderApiController {

    private final SalesOrderCommandService commandService;

    public SalesOrderApiController(SalesOrderCommandService commandService) {
        this.commandService = commandService;
    }

    /**
     * 판매 등록 → 201 + {@code Location: /api/v1/sales-orders/{orderId}} + 등록된 판매(서버 계산 금액·판매번호·품목).
     * 400 입력 오류·판매일 범위·같은 옵션 단가 다름 / 404 거래처·옵션 없음 / 409 비활성 거래처·판매중지 옵션.
     */
    @PostMapping
    public ResponseEntity<SalesOrderResponse> create(@AuthenticationPrincipal LoginUser actor,
                                                     @Valid @RequestBody SalesOrderCreateRequest request) {
        SalesOrderResponse created = commandService.create(actor.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/sales-orders/" + created.orderId())).body(created);
    }
}
