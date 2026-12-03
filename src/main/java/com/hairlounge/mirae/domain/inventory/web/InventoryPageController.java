package com.hairlounge.mirae.domain.inventory.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 재고 관리 화면 (T05-04 — M06, 설계: docs/menus/M06-inventory.md 2장).
 *
 * <p>서버는 골격만 그린다. 현황·입고·조정·이력·재고 금액은 static/js/inventory/*.js 가 REST API 로 처리한다.
 * 조정 버튼·재고 금액은 관리자에게만 그린다(sec:authorize) — 실제 통제는 서버 API 권한 검사.
 * 권한: 로그인 사용자 (SecurityConfig 의 "그 밖의 요청은 로그인").</p>
 */
@Controller
public class InventoryPageController {

    /** 재고 현황 + 입고·조정 대화상자 */
    @GetMapping("/inventories")
    public String inventoriesPage() {
        return "inventory/inventories";
    }

    /** 재고 이력 (?skuId= 로 옵션 하나만 — JS 가 주소의 값을 읽는다) */
    @GetMapping("/inventories/transactions")
    public String transactionsPage() {
        return "inventory/transactions";
    }
}
