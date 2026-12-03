package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.dto.ProductCategoryResponse;
import com.hairlounge.mirae.domain.product.mapper.ProductCategoryMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 상품 카테고리 조회. (T03-01 — F-PRD-01, 설계: docs/menus/M03-product.md 3.1)
 *
 * <p>목록은 페이지 없는 배열이다 — 카테고리는 10개 안팎이고 상품 등록 화면의 선택 목록으로 쓰인다
 * (공통 페이지 규칙의 예외, 2026-12-03 사용자 결정). 조회는 로그인 사용자 모두 가능.</p>
 */
@Service
@Transactional(readOnly = true)
public class ProductCategoryQueryService {

    private final ProductCategoryMapper categoryMapper;

    public ProductCategoryQueryService(ProductCategoryMapper categoryMapper) {
        this.categoryMapper = categoryMapper;
    }

    /**
     * 카테고리 목록 (정렬 순서 → 이름 순).
     *
     * @param activeOnly true 면 사용 중인 카테고리만
     */
    public List<ProductCategoryResponse> list(boolean activeOnly) {
        return categoryMapper.findAll(activeOnly);
    }

    /**
     * 카테고리 상세.
     *
     * @throws BusinessException 404 {@code CATEGORY_NOT_FOUND}
     */
    public ProductCategoryResponse detail(long categoryId) {
        return categoryMapper.findById(categoryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
    }
}
