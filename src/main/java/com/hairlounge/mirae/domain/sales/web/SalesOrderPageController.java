package com.hairlounge.mirae.domain.sales.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * 판매 관리 화면 (T06-04 — M05, 설계: docs/menus/M05-sales.md 2장).
 *
 * <p>서버는 골격만 그린다. 목록·등록·수정·상세·확정·취소·삭제는 static/js/sales/*.js 가 REST API(/api/v1/sales-orders)로 처리한다.
 * 판매 ID 는 화면에 {@code data-order-id} 로 넣고 JS 가 읽는다 — 없는 판매면 JS 가 API 의 404 를 받아 안내한다.
 * 경로의 판매 ID 는 숫자만 받는다 (숫자가 아니면 이 컨트롤러와 맞지 않아 404).</p>
 *
 * <p>권한: 로그인 사용자 (SecurityConfig 의 "그 밖의 요청은 로그인"). 취소 권한(일반 사용자는 본인 등록 건만)은 API 가 판단한다
 * — 화면은 [취소] 버튼을 모두에게 보여 주고 403 문구를 알린다 (2026-12-08 사용자 결정).</p>
 */
@Controller
public class SalesOrderPageController {

    /** 판매 목록 (기본 기간 이번 달 — JS 가 채움, ?customerId= 로 거래처 하나만) */
    @GetMapping("/sales-orders")
    public String listPage() {
        return "sales/orders";
    }

    /** 판매 등록 */
    @GetMapping("/sales-orders/new")
    public String newPage() {
        return "sales/order-form";
    }

    /** 판매 수정 — 같은 화면을 쓴다. 임시 저장이 아니면 JS 가 수정할 수 없다고 안내한다 */
    @GetMapping("/sales-orders/{orderId:\\d+}/edit")
    public String editPage(@PathVariable long orderId, Model model) {
        model.addAttribute("orderId", orderId);
        return "sales/order-form";
    }

    /** 판매 상세 — 확정·취소·삭제·수정 이동 */
    @GetMapping("/sales-orders/{orderId:\\d+}")
    public String detailPage(@PathVariable long orderId, Model model) {
        model.addAttribute("orderId", orderId);
        return "sales/order-detail";
    }
}
