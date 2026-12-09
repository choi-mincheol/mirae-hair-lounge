package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.sales.dto.LastSalePriceResponse;
import com.hairlounge.mirae.domain.sales.service.SalesOrderQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 지난번 판매 단가 API (T09-07 — 판매 등록 화면에서 "이 거래처에 이 옵션을 마지막으로 판 단가" 를 보여 준다).
 * 명세: docs/menus/M05-sales.md 4.6, docs/04-api-spec.md
 *
 * <p>주소는 거래처 아래(거래처의 판매 기록)지만 데이터는 판매 기록이라 판매 도메인에 둔다.
 * <b>권한</b>: 로그인 사용자 누구나 (조회만 — {@code /api/v1/customers/**} 의 GET 은 기본 "로그인 필요" 규칙, SecurityConfig 변경 없음).
 * 옵션 ID 로 묶어 묻는 한정된 조회라 페이지 없이 목록으로 돌려준다 (최대 100개).</p>
 */
@RestController
public class LastSalePriceApiController {

    private final SalesOrderQueryService queryService;

    public LastSalePriceApiController(SalesOrderQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 옵션별 마지막 판매 단가 → 200 {@code [{skuId, unitPrice, orderDate, orderNo}]} (확정된 판매만, 기록 없는 옵션은 빠짐, 옵션 ID 순).
     * 400 옵션 없음·100개 초과·숫자 아님 / 404 거래처 없음·삭제.
     *
     * @param skuIds 옵션 ID — {@code ?skuIds=1&skuIds=2} 처럼 반복
     */
    @GetMapping("/api/v1/customers/{customerId}/last-sale-prices")
    public List<LastSalePriceResponse> lastPrices(@PathVariable long customerId,
                                                  @RequestParam(required = false) List<Long> skuIds) {
        return queryService.lastPrices(customerId, skuIds);
    }
}
