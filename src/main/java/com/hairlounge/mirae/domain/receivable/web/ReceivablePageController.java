package com.hairlounge.mirae.domain.receivable.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 외상(미수금)·수금 화면 (M08). (T09-01b — 설계: docs/menus/M08-receivable.md 2장)
 *
 * <p>화면 골격만 그리고, 데이터 조회·저장은 static/js/receivable/*.js 가 REST API
 * ({@code /api/v1/receivables}, {@code /api/v1/receipts})로 한다. 로그인한 사용자는 모두 현황·내역을 보고 수금을 등록할 수 있다.
 * 수금 삭제 버튼은 관리자에게만 그리고(템플릿 {@code sec:authorize}), 실제 통제는 서버 API 권한 검사
 * (URL 규칙 {@code RECEIPT_MENU_APIS} + {@code @PreAuthorize})가 한다.</p>
 */
@Controller
public class ReceivablePageController {

    /** 거래처별 미수금 현황 + 수금 등록 대화상자 */
    @GetMapping("/receivables")
    public String receivablesPage() {
        return "receivable/receivables";
    }

    /** 수금 내역 (주소의 ?customerId= 로 거래처 하나만) — 관리자는 삭제 버튼 */
    @GetMapping("/receipts")
    public String receiptsPage() {
        return "receivable/receipts";
    }
}
