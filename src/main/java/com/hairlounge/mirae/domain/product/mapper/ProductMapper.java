package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.ProductSortColumn;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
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

    /**
     * 상품 목록 CSV 줄 (T09-04b) — 목록과 같은 조건·정렬, 옵션 1개 = 1줄(삭제된 옵션 제외, 상품 안에서 옵션 표시 순서),
     * 옵션이 없는 상품도 한 줄. 최대 {@code limit} 줄 — 부르는 쪽은 한도 + 1 을 넘겨 초과를 알아낸다.
     */
    List<ProductExportRow> exportRows(@Param("cond") ProductSearchCondition condition, @Param("sort") Sort<ProductSortColumn> sort,
                                      @Param("limit") int limit);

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

    /**
     * 삭제되지 않은 상품 행을 잠그고(FOR UPDATE) 상품코드를 돌려준다 (T03-03).
     *
     * <p>상품·옵션 변경은 먼저 이것을 부른다 — 같은 상품의 옵션 추가·삭제가 동시에 와도 하나씩 처리되어
     * "옵션 최소 1개"·"옵션명 중복 금지" 같은 판단이 깨지지 않는다 (S-019).</p>
     *
     * @return 상품코드. 없거나 삭제됐으면 빈 Optional
     */
    Optional<String> lockForUpdate(long productId);

    /** 공통 정보 수정 (상품코드·채번 번호는 바꾸지 않는다) */
    int update(@Param("productId") long productId, @Param("categoryId") long categoryId,
               @Param("productName") String productName, @Param("brand") String brand, @Param("spec") String spec,
               @Param("unit") ProductUnit unit, @Param("memo") String memo,
               @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /** 논리 삭제 (옵션은 {@link ProductSkuMapper#softDeleteByProduct} 로 함께) */
    int softDelete(@Param("productId") long productId, @Param("now") OffsetDateTime now, @Param("deletedBy") long deletedBy);

    /**
     * 옵션 코드 순번 채번 — 상품의 마지막 순번을 1 올리고 올린 값을 돌려준다 (T03-03, 옵션 추가).
     * 같은 트랜잭션에서 여러 번 부를 수 있어 XML 에서 1차 캐시를 끈다 (S-043).
     */
    Integer nextSkuSeq(long productId);
}
