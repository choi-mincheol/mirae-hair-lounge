package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.dto.ProductCategoryResponse;
import com.hairlounge.mirae.domain.product.dto.ProductCreateRequest;
import com.hairlounge.mirae.domain.product.dto.ProductResponse;
import com.hairlounge.mirae.domain.product.dto.SkuCreateRequest;
import com.hairlounge.mirae.domain.product.mapper.ProductCategoryMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductInsertParam;
import com.hairlounge.mirae.domain.product.mapper.ProductMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuInsertParam;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 상품 등록·수정·삭제 (관리자). (T03-02 — F-PRD-02, 설계: docs/menus/M03-product.md 0장·3.2)
 *
 * <p><b>상품 등록 규칙</b></p>
 * <ul>
 *   <li>상품 공통 정보 + 옵션 1~100개를 한 트랜잭션으로 등록한다. 옵션 없는 상품은 옵션명 없는 기본 옵션 1개</li>
 *   <li>옵션이 2개 이상이면 모두 옵션명 필수(400), 상품 안에서 옵션명 중복 불가 — 대소문자 무시(409 {@code PRODUCT_OPTION_DUPLICATED})</li>
 *   <li>사용 안 함 카테고리에는 등록할 수 없다 (400) — 화면 선택 목록에서도 빠져 있다</li>
 *   <li>코드 자동 채번: 상품 {@code 카테고리코드-0001}(카테고리의 마지막 번호 + 1), 옵션 {@code 상품코드-01}, 기본 옵션은 상품코드 그대로.
 *       직접 입력한 코드와 겹치는 번호는 건너뛴다. 삭제된 상품·옵션의 코드도 다시 쓰지 않는다 (409 {@code PRODUCT_CODE_DUPLICATED})</li>
 *   <li>옵션별 재고 행(0개) 생성은 재고 테이블이 생기는 T05-01 에서 이 메서드에 붙인다</li>
 * </ul>
 *
 * <p>감사 로그는 T08-01 에서 연결한다 — 지금은 애플리케이션 로그에 누가 무엇을 했는지 남긴다.</p>
 */
@Service
@Transactional
public class ProductCommandService {

    private static final Logger log = LoggerFactory.getLogger(ProductCommandService.class);

    /** 옵션명 유일 인덱스 (V3) — 동시 요청 충돌이 옵션명 때문인지 구분한다 (나머지 유일 제약은 모두 코드) */
    static final String OPTION_UNIQUE_INDEX = "uk_product_sku_option";

    /** 자동 채번이 직접 입력한 코드와 계속 겹칠 때 무한히 돌지 않게 하는 상한 */
    private static final int MAX_CODE_ATTEMPTS = 1000;

    /** 옵션 코드 최대 길이 (DB {@code product_sku.sku_code} VARCHAR(20)) */
    private static final int MAX_SKU_CODE_LENGTH = 20;

    private final ProductMapper productMapper;
    private final ProductSkuMapper skuMapper;
    private final ProductCategoryMapper categoryMapper;
    private final ProductQueryService queryService;

    public ProductCommandService(ProductMapper productMapper, ProductSkuMapper skuMapper,
                                 ProductCategoryMapper categoryMapper, ProductQueryService queryService) {
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
        this.categoryMapper = categoryMapper;
        this.queryService = queryService;
    }

    /**
     * 상품과 옵션을 등록한다.
     *
     * @param actorId 등록하는 관리자 ID
     * @return 등록된 상품 상세 (옵션·매입가 포함)
     * @throws BusinessException 404 카테고리 없음 / 400 사용 안 함 카테고리·옵션명 누락·옵션 코드 길이 초과 / 409 코드·옵션명 중복
     */
    public ProductResponse create(long actorId, ProductCreateRequest request) {
        ProductCategoryResponse category = categoryMapper.findById(request.categoryId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
        if (!category.active()) {
            throw invalid("categoryId", "사용하지 않는 카테고리에는 상품을 등록할 수 없습니다.");
        }
        List<SkuDraft> drafts = toDrafts(request.skus());

        String productCode = request.productCode() != null
                ? checkedManualProductCode(request.productCode(), drafts)
                : nextProductCode(category, drafts);
        int lastSkuSeq = assignSkuCodes(productCode, drafts);

        ProductInsertParam product = new ProductInsertParam(productCode, category.categoryId(), request.productName().trim(),
                blankToNull(request.brand()), blankToNull(request.spec()), request.unit(), blankToNull(request.memo()),
                lastSkuSeq, actorId);
        try {
            productMapper.insert(product);
            for (int i = 0; i < drafts.size(); i++) {
                SkuDraft d = drafts.get(i);
                skuMapper.insert(new ProductSkuInsertParam(product.getProductId(), d.code, d.optionName, d.purchasePrice,
                        d.salePrice, d.safetyStock, i, actorId));
            }
        } catch (DuplicateKeyException e) {
            // 위의 확인과 등록 사이에 같은 코드·옵션명이 먼저 등록된 경우 (동시 요청).
            // 이미 실패한 트랜잭션에서는 다시 조회할 수 없어 제약 이름으로 구분한다 (S-011)
            throw new BusinessException(violates(e, OPTION_UNIQUE_INDEX)
                    ? ErrorCode.PRODUCT_OPTION_DUPLICATED : ErrorCode.PRODUCT_CODE_DUPLICATED);
        }
        log.info("상품 등록: productId={}, code={}, skus={}, by={}", product.getProductId(), productCode, drafts.size(), actorId);
        return queryService.detail(product.getProductId(), true);
    }

    // ===== 옵션 정리·코드 채번 =====

    /**
     * 요청 옵션을 정리한다 — 옵션명·코드 공백 정리, 빈 가격·안전재고는 0.
     * 옵션이 2개 이상이면 옵션명 필수, 요청 안에서 옵션명(대소문자 무시)·코드 중복 금지.
     */
    private static List<SkuDraft> toDrafts(List<SkuCreateRequest> skus) {
        List<SkuDraft> drafts = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < skus.size(); i++) {
            SkuCreateRequest sku = skus.get(i);
            String optionName = blankToNull(sku.optionName());
            if (optionName == null && skus.size() > 1) {
                throw invalid("skus[" + i + "].optionName", "옵션이 2개 이상이면 모든 옵션에 옵션명을 입력해 주세요.");
            }
            if (optionName != null && !names.add(optionName.toLowerCase(Locale.ROOT))) {
                throw new BusinessException(ErrorCode.PRODUCT_OPTION_DUPLICATED, "같은 옵션명을 두 번 입력했습니다: " + optionName);
            }
            if (sku.skuCode() != null && !codes.add(sku.skuCode())) {
                throw new BusinessException(ErrorCode.PRODUCT_CODE_DUPLICATED, "같은 옵션 코드를 두 번 입력했습니다: " + sku.skuCode());
            }
            drafts.add(new SkuDraft(sku.skuCode(), optionName,
                    sku.purchasePrice() == null ? BigDecimal.ZERO : sku.purchasePrice(), sku.salePrice(),
                    sku.safetyStock() == null ? 0 : sku.safetyStock()));
        }
        return drafts;
    }

    /** 직접 입력한 상품코드 — 이미 쓰였으면(삭제된 상품 포함) 409. 기본 옵션 코드(= 상품코드)도 비어 있어야 한다 */
    private String checkedManualProductCode(String productCode, List<SkuDraft> drafts) {
        if (productMapper.existsByCode(productCode) || (needsProductCodeAsSkuCode(drafts) && skuMapper.existsByCode(productCode))) {
            throw new BusinessException(ErrorCode.PRODUCT_CODE_DUPLICATED, "이미 사용 중인 상품코드입니다: " + productCode);
        }
        return productCode;
    }

    /**
     * 상품코드 자동 채번 — 카테고리 번호를 1씩 올리며 아직 쓰이지 않은 코드를 찾는다.
     * 번호는 DB 에서 원자적으로 올리므로 동시 등록에도 겹치지 않는다. 쓰지 못한 번호는 건너뛴 채로 둔다(재사용 안 함).
     */
    private String nextProductCode(ProductCategoryResponse category, List<SkuDraft> drafts) {
        boolean defaultSku = needsProductCodeAsSkuCode(drafts);
        for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
            Integer seq = categoryMapper.nextProductSeq(category.categoryId());
            if (seq == null) {
                throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND); // 그 사이 카테고리가 삭제됨
            }
            String code = category.categoryCode() + "-" + String.format("%04d", seq);
            if (!productMapper.existsByCode(code) && !(defaultSku && skuMapper.existsByCode(code))) {
                return code;
            }
        }
        throw new IllegalStateException("상품코드 자동 채번 실패: 카테고리 " + category.categoryCode());
    }

    /**
     * 코드가 비어 있는 옵션에 코드를 붙인다 — 기본 옵션(옵션명 없음)은 상품코드, 나머지는 {@code 상품코드-01} 부터.
     * 직접 입력한 옵션 코드는 이미 쓰였는지 확인한다.
     *
     * @return 마지막으로 쓴 옵션 순번 (상품의 {@code last_sku_seq} 로 저장 — 옵션 추가 때 이어서 쓴다)
     */
    private int assignSkuCodes(String productCode, List<SkuDraft> drafts) {
        Set<String> reserved = new HashSet<>();
        for (SkuDraft d : drafts) {
            if (d.code != null) {
                if (skuMapper.existsByCode(d.code)) {
                    throw new BusinessException(ErrorCode.PRODUCT_CODE_DUPLICATED, "이미 사용 중인 옵션 코드입니다: " + d.code);
                }
                reserved.add(d.code);
            }
        }
        int seq = 0;
        for (int i = 0; i < drafts.size(); i++) {
            SkuDraft d = drafts.get(i);
            if (d.code != null) {
                continue;
            }
            if (d.optionName == null) {
                d.code = productCode;
                continue;
            }
            String code;
            int attempts = 0;
            do {
                seq++;
                code = productCode + "-" + String.format("%02d", seq);
                if (++attempts > MAX_CODE_ATTEMPTS) {
                    throw new IllegalStateException("옵션 코드 자동 채번 실패: 상품 " + productCode);
                }
            } while (reserved.contains(code) || skuMapper.existsByCode(code));
            if (code.length() > MAX_SKU_CODE_LENGTH) {
                throw invalid("skus[" + i + "].skuCode", "상품코드가 길어 옵션 코드를 만들 수 없습니다. 옵션 코드를 직접 입력해 주세요.");
            }
            d.code = code;
            reserved.add(code);
        }
        return seq;
    }

    /** 기본 옵션(옵션명·코드 없음)이 있어 상품코드를 옵션 코드로도 쓰는가 */
    private static boolean needsProductCodeAsSkuCode(List<SkuDraft> drafts) {
        return drafts.stream().anyMatch(d -> d.optionName == null && d.code == null);
    }

    // ===== 도우미 =====

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static BusinessException invalid(String field, String reason) {
        return new BusinessException(ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail(field, reason)));
    }

    /** DB 오류 메시지에 이 제약 이름이 있는가 (PostgreSQL 은 위반한 제약 이름을 메시지에 담는다) */
    private static boolean violates(DuplicateKeyException e, String constraintName) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.contains(constraintName);
    }

    /** 등록 중인 옵션 — 코드는 채번하면서 채운다 */
    private static final class SkuDraft {
        private String code;
        private final String optionName;
        private final BigDecimal purchasePrice;
        private final BigDecimal salePrice;
        private final int safetyStock;

        private SkuDraft(String code, String optionName, BigDecimal purchasePrice, BigDecimal salePrice, int safetyStock) {
            this.code = code;
            this.optionName = optionName;
            this.purchasePrice = purchasePrice;
            this.salePrice = salePrice;
            this.safetyStock = safetyStock;
        }
    }
}
