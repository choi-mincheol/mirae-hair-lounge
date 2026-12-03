package com.hairlounge.mirae.domain.customer.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 거래처(미용실) 관리 화면 (M04). (T04-03 — 설계: docs/menus/M04-customer.md 1장)
 *
 * <p>화면 골격만 그리고, 데이터 조회·저장은 static/js/customer/customers.js 가 REST API(/api/v1/customers)로 한다.
 * 로그인한 사용자는 모두 보고·등록·수정할 수 있다. 비활성·삭제 버튼은 관리자에게만 그리고(템플릿 {@code sec:authorize}),
 * 실제 통제는 서버 API 권한 검사(URL 규칙 {@code CUSTOMER_MENU_APIS} + {@code @PreAuthorize})가 한다.
 * 대표자 연락처는 API 가 마스킹해 보내고, 원문은 [보기]·수정 때만 따로 요청한다 (요청이 기록된다).</p>
 */
@Controller
public class CustomerPageController {

    /** 거래처 목록 + 상세·등록/수정 대화상자 */
    @GetMapping("/customers")
    public String customersPage() {
        return "customer/customers";
    }
}
