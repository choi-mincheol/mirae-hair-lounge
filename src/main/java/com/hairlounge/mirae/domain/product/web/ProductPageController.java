package com.hairlounge.mirae.domain.product.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 상품 관리 화면 (M03). (T03-04 — 설계: docs/menus/M03-product.md 1장)
 *
 * <p>화면 골격만 그리고, 데이터 조회·저장은 static/js/product/*.js 가 REST API(/api/v1/products, /api/v1/product-categories)로 한다.
 * 로그인한 사용자는 모두 볼 수 있다 — 등록·수정·삭제 버튼은 관리자에게만 그리고(템플릿 {@code sec:authorize}),
 * 실제 통제는 서버 API 권한 검사(URL 규칙 + {@code @PreAuthorize})가 한다. 매입가는 API 가 관리자에게만 보낸다.</p>
 */
@Controller
public class ProductPageController {

    /** 상품 목록 + 등록/수정 대화상자 */
    @GetMapping("/products")
    public String productsPage() {
        return "product/products";
    }

    /** 카테고리 관리 */
    @GetMapping("/products/categories")
    public String categoriesPage() {
        return "product/categories";
    }
}
