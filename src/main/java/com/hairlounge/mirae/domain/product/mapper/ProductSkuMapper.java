package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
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

    /**
     * 판매 등록용 옵션 정보 (T06-01) — 삭제되지 않은 옵션 중 상품도 삭제되지 않은 것만. 판매중지 옵션은 포함한다(호출하는 쪽이 판단).
     *
     * @param skuIds 비어 있으면 안 된다 (판매 품목은 1개 이상)
     */
    List<SkuSaleInfo> findSaleInfoByIds(@Param("skuIds") Collection<Long> skuIds);

    /** 이 옵션 코드를 쓰는 옵션이 있는가 — <b>삭제된 옵션 포함</b> (코드 재사용 금지) */
    boolean existsByCode(String skuCode);

    /**
     * 옵션을 등록한다. 등록 후 {@code param.getSkuId()} 에 생성된 ID 가 채워진다.
     *
     * @throws org.springframework.dao.DuplicateKeyException 옵션 코드(uk_product_sku_code) 또는
     *         상품 안 옵션명(uk_product_sku_option)이 겹칠 때
     */
    int insert(ProductSkuInsertParam param);

    /**
     * 옵션 수정 (옵션 코드·상태는 그대로). (T03-03)
     *
     * @throws org.springframework.dao.DuplicateKeyException 상품 안 옵션명이 겹칠 때
     */
    int update(@Param("skuId") long skuId, @Param("optionName") String optionName,
               @Param("purchasePrice") BigDecimal purchasePrice, @Param("salePrice") BigDecimal salePrice,
               @Param("safetyStock") int safetyStock, @Param("sortOrder") int sortOrder,
               @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /** 옵션 하나의 판매 상태 변경 */
    int updateStatus(@Param("skuId") long skuId, @Param("status") SkuStatus status,
                     @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /** 상품의 (삭제되지 않은) 모든 옵션 판매 상태 변경 */
    int updateStatusByProduct(@Param("productId") long productId, @Param("status") SkuStatus status,
                              @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /** 옵션 하나 논리 삭제 */
    int softDelete(@Param("skuId") long skuId, @Param("now") OffsetDateTime now, @Param("deletedBy") long deletedBy);

    /** 상품의 (삭제되지 않은) 모든 옵션 논리 삭제 — 상품 삭제와 함께 */
    int softDeleteByProduct(@Param("productId") long productId, @Param("now") OffsetDateTime now,
                            @Param("deletedBy") long deletedBy);
}
