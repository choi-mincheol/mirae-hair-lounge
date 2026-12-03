package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.ProductSortColumn;
import com.hairlounge.mirae.global.common.Sort;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 상품(product) SQL. (T03-02, 명세: docs/tables/product.md, XML: mapper/product/ProductMapper.xml)
 *
 * <p>조회는 모두 <b>삭제되지 않은 상품만</b> 본다. 코드 존재 확인만 삭제된 상품까지 본다 (코드 재사용 금지).</p>
 */
@Mapper
public interface ProductMapper {

    /** 검색 조건에 맞는 상품 한 페이지 (옵션 제외 — {@link ProductSkuMapper#findByProductIds} 로 따로) */
    List<ProductRow> search(@Param("cond") ProductSearchCondition condition, @Param("sort") Sort<ProductSortColumn> sort,
                            @Param("limit") int limit, @Param("offset") long offset);

    /** 검색 조건에 맞는 상품 수 */
    long count(@Param("cond") ProductSearchCondition condition);

    /** 삭제되지 않은 상품 하나. 없거나 삭제됐으면 빈 Optional. */
    Optional<ProductRow> findById(long productId);

    /** 이 상품코드를 쓰는 상품이 있는가 — <b>삭제된 상품 포함</b> */
    boolean existsByCode(String productCode);

    /**
     * 상품을 등록한다. 등록 후 {@code param.getProductId()} 에 생성된 ID 가 채워진다.
     *
     * @throws org.springframework.dao.DuplicateKeyException 상품코드가 이미 있을 때 (동시 등록)
     */
    int insert(ProductInsertParam param);
}
