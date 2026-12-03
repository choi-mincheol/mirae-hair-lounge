package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.dto.ProductCategoryResponse;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 상품 카테고리(product_category) SQL. (T03-01, 명세: docs/tables/product_category.md, XML: mapper/product/ProductCategoryMapper.xml)
 */
@Mapper
public interface ProductCategoryMapper {

    /**
     * 카테고리 목록 — 정렬 순서 → 이름 순. 카테고리별 (삭제되지 않은) 상품 수 포함.
     *
     * @param activeOnly true 면 사용 중인 카테고리만 (상품 등록 화면의 선택 목록용)
     */
    List<ProductCategoryResponse> findAll(@Param("activeOnly") boolean activeOnly);

    /** 카테고리 상세. 없으면 빈 Optional. */
    Optional<ProductCategoryResponse> findById(long categoryId);

    /** 이 코드를 쓰는 카테고리가 있는가 */
    boolean existsByCode(String categoryCode);

    /**
     * 이 이름을 쓰는 (다른) 카테고리가 있는가.
     *
     * @param excludeCategoryId 수정할 때 자기 자신을 빼려면 그 ID, 등록할 때는 null
     */
    boolean existsByName(@Param("categoryName") String categoryName, @Param("excludeCategoryId") Long excludeCategoryId);

    /**
     * 상품코드 자동 채번 — 카테고리의 마지막 번호를 1 올리고 올린 값을 돌려준다 (T03-02).
     *
     * <p>{@code UPDATE … RETURNING} 한 문장이라 동시 등록에서도 번호가 겹치지 않는다 (먼저 온 트랜잭션이 끝날 때까지 행 잠금).
     * 같은 트랜잭션에서 여러 번 부르므로 XML 에서 MyBatis 1차 캐시를 쓰지 않게 했다 ({@code flushCache}) — S-043.</p>
     *
     * @return 올린 번호. 없는 카테고리면 null
     */
    Integer nextProductSeq(long categoryId);

    /**
     * 카테고리를 등록한다. 등록 후 {@code param.getCategoryId()} 에 생성된 ID 가 채워진다.
     *
     * @throws org.springframework.dao.DuplicateKeyException 코드·이름이 이미 있을 때 (동시 등록)
     */
    int insert(ProductCategoryInsertParam param);

    /**
     * 이름·정렬 순서·사용 여부를 바꾼다 (코드는 바꾸지 않는다).
     *
     * @return 갱신된 행 수 (없는 카테고리면 0)
     * @throws org.springframework.dao.DuplicateKeyException 이름이 다른 카테고리와 겹칠 때 (동시 수정)
     */
    int update(@Param("categoryId") long categoryId, @Param("categoryName") String categoryName,
               @Param("sortOrder") int sortOrder, @Param("active") boolean active,
               @Param("now") OffsetDateTime now, @Param("updatedBy") long updatedBy);

    /**
     * 이 카테고리에 연결된 상품 수 — <b>삭제된 상품 포함</b>. (FK 가 삭제를 막는 기준과 같다)
     */
    long countAllProducts(long categoryId);

    /**
     * 카테고리를 삭제한다 (실제 삭제).
     *
     * @return 삭제된 행 수
     * @throws org.springframework.dao.DataIntegrityViolationException 그 사이 상품이 연결됐을 때 (FK)
     */
    int delete(long categoryId);
}
