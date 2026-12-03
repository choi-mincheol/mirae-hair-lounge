package com.hairlounge.mirae.domain.product.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 상품 옵션(product_sku) SQL. (T03-02, 명세: docs/tables/product_sku.md, XML: mapper/product/ProductSkuMapper.xml)
 */
@Mapper
public interface ProductSkuMapper {

    /**
     * 여러 상품의 삭제되지 않은 옵션 — 상품 ID → 정렬 순서 → 옵션 ID 순. (목록 한 페이지의 옵션을 한 번에 읽는다)
     *
     * @param productIds 비어 있으면 안 된다 (호출하는 쪽에서 0건이면 부르지 않는다)
     */
    List<ProductSkuRow> findByProductIds(@Param("productIds") Collection<Long> productIds);

    /** 이 옵션 코드를 쓰는 옵션이 있는가 — <b>삭제된 옵션 포함</b> (코드 재사용 금지) */
    boolean existsByCode(String skuCode);

    /**
     * 옵션을 등록한다. 등록 후 {@code param.getSkuId()} 에 생성된 ID 가 채워진다.
     *
     * @throws org.springframework.dao.DuplicateKeyException 옵션 코드(uk_product_sku_code) 또는
     *         상품 안 옵션명(uk_product_sku_option)이 겹칠 때
     */
    int insert(ProductSkuInsertParam param);
}
