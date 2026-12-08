package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.domain.ProductSortColumn;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.dto.ProductResponse;
import com.hairlounge.mirae.domain.product.dto.SkuResponse;
import com.hairlounge.mirae.domain.product.mapper.ProductMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductRow;
import com.hairlounge.mirae.domain.product.mapper.ProductSearchCondition;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuRow;
import com.hairlounge.mirae.domain.product.mapper.SkuSaleInfo;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 상품 목록·상세 조회. (T03-02 — F-PRD-03·04, 설계: docs/menus/M03-product.md 3.2)
 *
 * <p>상품 한 페이지를 읽은 뒤 그 상품들의 옵션을 <b>한 번에</b> 읽어 묶는다 (상품마다 옵션을 따로 읽지 않는다 — N+1 방지).
 * 매입가는 호출하는 쪽이 정한 {@code showPurchasePrice}(관리자 여부)에 따라 응답에서 뺀다.</p>
 */
@Service
@Transactional(readOnly = true)
public class ProductQueryService {

    /** 기본 정렬: 상품코드 오름차순 — 코드가 카테고리 접두어로 시작해 카테고리별로 모여 보인다 */
    static final Sort<ProductSortColumn> DEFAULT_SORT = new Sort<>(ProductSortColumn.PRODUCT_CODE, SortDirection.ASC);

    private final ProductMapper productMapper;
    private final ProductSkuMapper skuMapper;

    public ProductQueryService(ProductMapper productMapper, ProductSkuMapper skuMapper) {
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
    }

    /**
     * 상품을 검색한다 (상품 단위 페이지, 각 상품에 옵션 포함, 삭제된 상품·옵션 제외).
     *
     * @param keyword           상품명·상품코드·브랜드·옵션명·옵션 코드 부분 일치 (null 이면 조건 없음)
     * @param status            ON_SALE 판매중 옵션이 있는 상품 / STOPPED 모두 중지된 상품
     * @param sort              {@code productCode|productName|createdAt[,asc|desc]} — 허용 외 400
     * @param showPurchasePrice false 면 옵션 매입가를 응답에서 뺀다 (일반 사용자)
     */
    public PageResponse<ProductResponse> search(String keyword, Long categoryId, SkuStatus status, PageRequest page,
                                                String sort, boolean showPurchasePrice) {
        Sort<ProductSortColumn> order = Sort.parse(sort, ProductSortColumn.class, DEFAULT_SORT);
        ProductSearchCondition condition = new ProductSearchCondition(LikePattern.escape(keyword), categoryId, status);

        long total = productMapper.count(condition);
        List<ProductResponse> content = total == 0 ? List.of()
                : withSkus(productMapper.search(condition, order, page.size(), page.offset()), showPurchasePrice);
        return PageResponse.of(content, page, total);
    }

    /**
     * 상품 상세 (옵션 포함).
     *
     * @throws BusinessException 404 {@code PRODUCT_NOT_FOUND} — 없거나 삭제된 상품
     */
    public ProductResponse detail(long productId, boolean showPurchasePrice) {
        ProductRow row = productMapper.findById(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        return withSkus(List.of(row), showPurchasePrice).getFirst();
    }

    /**
     * 판매 등록용 옵션 정보를 옵션 ID 로 묶어 돌려준다 (T06-01 — 판매 도메인이 상품 Mapper 를 직접 쓰지 않도록 여기서 제공).
     * 없거나 삭제된 옵션(상품 삭제 포함)은 결과에 없다. 판매중지 옵션은 들어 있다 — 판단은 판매 서비스가 한다.
     *
     * @param skuIds 옵션 ID 들 (비어 있으면 빈 결과)
     */
    public Map<Long, SkuSaleInfo> findSaleInfo(Collection<Long> skuIds) {
        if (skuIds.isEmpty()) {
            return Map.of();
        }
        return skuMapper.findSaleInfoByIds(skuIds).stream()
                .collect(Collectors.toMap(SkuSaleInfo::skuId, info -> info));
    }

    /** 상품 행들에 옵션을 붙인다 — 옵션은 한 번의 조회로 읽어 상품 ID 로 묶는다 (상품 순서는 그대로) */
    private List<ProductResponse> withSkus(List<ProductRow> rows, boolean showPurchasePrice) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, List<SkuResponse>> skusByProduct = skuMapper.findByProductIds(rows.stream().map(ProductRow::productId).toList())
                .stream()
                .collect(Collectors.groupingBy(ProductSkuRow::productId,
                        Collectors.mapping(sku -> SkuResponse.of(sku, showPurchasePrice), Collectors.toList())));
        return rows.stream()
                .map(row -> ProductResponse.of(row, skusByProduct.getOrDefault(row.productId(), List.of())))
                .toList();
    }
}
