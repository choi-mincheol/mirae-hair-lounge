package com.hairlounge.mirae.domain.sales.web;

import com.hairlounge.mirae.domain.customer.dto.CustomerStatementInfo;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.service.CompanyProperties;
import com.hairlounge.mirae.domain.sales.service.SalesOrderQueryService;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.security.LoginUser;
import com.hairlounge.mirae.global.util.Masking;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * 판매 관리 화면 (T06-04 — M05, 설계: docs/menus/M05-sales.md 2장).
 *
 * <p>서버는 골격만 그린다. 목록·등록·수정·상세·확정·취소·삭제는 static/js/sales/*.js 가 REST API(/api/v1/sales-orders)로 처리한다.
 * 판매 ID 는 화면에 {@code data-order-id} 로 넣고 JS 가 읽는다 — 없는 판매면 JS 가 API 의 404 를 받아 안내한다.
 * 경로의 판매 ID 는 숫자만 받는다 (숫자가 아니면 이 컨트롤러와 맞지 않아 404).</p>
 *
 * <p>권한: 로그인 사용자 (SecurityConfig 의 "그 밖의 요청은 로그인"). 취소 권한(일반 사용자는 본인 등록 건만)은 API 가 판단한다
 * — 화면은 [취소] 버튼을 모두에게 보여 주고 403 문구를 알린다 (2026-12-08 사용자 결정).</p>
 *
 * <p><b>거래명세서</b>(T06-05, F-SAL-06)만은 인쇄 문서라 서버가 내용까지 그린다 — JS 실행 여부와 관계없이 인쇄가 같게 나오도록.
 * 확정된 판매만 인쇄한다. 없는 판매는 404 오류 화면.</p>
 */
@Controller
public class SalesOrderPageController {

    /** 명세서 부수 — 첫 장은 언제나, 둘째 장(공급자 보관용)은 화면의 체크박스로 켤 때만 인쇄 */
    static final List<String> STATEMENT_COPIES = List.of("공급받는자 보관용", "공급자 보관용");

    /** 단위 표시 문구 (상품 화면과 같음) */
    static final Map<String, String> UNIT_LABELS = Map.of("EA", "개", "BOTTLE", "병", "BOX", "박스", "SET", "세트");

    private final SalesOrderQueryService salesOrderQueryService;
    private final CustomerQueryService customerQueryService;
    private final CompanyProperties companyProperties;

    public SalesOrderPageController(SalesOrderQueryService salesOrderQueryService, CustomerQueryService customerQueryService,
                                    CompanyProperties companyProperties) {
        this.salesOrderQueryService = salesOrderQueryService;
        this.customerQueryService = customerQueryService;
        this.companyProperties = companyProperties;
    }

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

    /**
     * 거래명세서 인쇄 화면 (T06-05). 사이드바 없는 A4 인쇄용 — [인쇄]·부수 선택은 static/js/sales/statement.js.
     *
     * <ul>
     *   <li>확정 건: 공급자(설정값 {@code mirae.company.*}, 빈 칸은 "(설정 필요)") / 공급받는자(거래처 — 대표자명 원문, 조회 기록) /
     *       품목 / 공급가액·세액·합계</li>
     *   <li>임시 저장·취소 건: 인쇄하지 않고 안내만 (거래처 정보도 조회하지 않는다)</li>
     *   <li>없는 판매: 404 오류 화면</li>
     * </ul>
     */
    @GetMapping("/sales-orders/{orderId:\\d+}/statement")
    public String statementPage(@PathVariable long orderId, @AuthenticationPrincipal LoginUser actor, Model model) {
        SalesOrderResponse order;
        try {
            order = salesOrderQueryService.detail(orderId);
        } catch (BusinessException e) {
            if (e.getErrorCode() == ErrorCode.SALES_ORDER_NOT_FOUND) {
                // 화면 컨트롤러의 BusinessException 은 500 이 되므로, 상태 코드 예외로 바꿔 공통 404 오류 화면을 보여 준다
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            throw e;
        }
        model.addAttribute("order", order);
        model.addAttribute("orderId", orderId);
        if (order.status() != SalesOrderStatus.CONFIRMED) {
            model.addAttribute("notice", order.status() == SalesOrderStatus.DRAFT
                    ? "임시 저장 판매는 확정한 뒤에 거래명세서를 인쇄할 수 있습니다."
                    : "취소된 판매는 거래명세서를 인쇄할 수 없습니다.");
            return "sales/statement";
        }

        CustomerStatementInfo customer = customerQueryService
                .findForStatement(actor.userId(), order.customerId(), order.orderNo()).orElse(null);
        model.addAttribute("supplier", StatementParty.of(companyProperties));
        model.addAttribute("supplierConfigured", companyProperties.isConfigured());
        model.addAttribute("receiver", customer != null ? StatementParty.of(customer)
                : new StatementParty(null, order.salonName(), null, null, null)); // 거래처 정보가 없으면 판매의 상호만
        model.addAttribute("copies", STATEMENT_COPIES);
        model.addAttribute("unitLabels", UNIT_LABELS);
        return "sales/statement";
    }

    /**
     * 명세서의 공급자·공급받는자 칸 한 덩어리 (화면 표시 전용).
     *
     * @param businessNo 등록번호
     * @param name       상호
     * @param ownerName  대표자
     * @param address    주소
     * @param tel        전화
     */
    public record StatementParty(String businessNo, String name, String ownerName, String address, String tel) {

        static StatementParty of(CompanyProperties c) {
            return new StatementParty(c.businessNo(), c.name(), c.ownerName(), c.address(), c.tel());
        }

        static StatementParty of(CustomerStatementInfo c) {
            return new StatementParty(c.businessNo(), c.salonName(), c.ownerName(), c.address(), c.salonTel());
        }

        /** 대표자명 원문이 로그에 남지 않게 마스킹한다 (ISMS L-4) */
        @Override
        public String toString() {
            return "StatementParty[name=" + name + ", ownerName=" + Masking.name(ownerName) + "]";
        }
    }
}
