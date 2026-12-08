package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.inventory.service.InventoryCommandService;
import com.hairlounge.mirae.domain.product.dto.ProductCategoryResponse;
import com.hairlounge.mirae.domain.product.dto.ProductCreateRequest;
import com.hairlounge.mirae.domain.product.dto.ProductResponse;
import com.hairlounge.mirae.domain.product.dto.ProductUpdateRequest;
import com.hairlounge.mirae.domain.product.dto.SkuCreateRequest;
import com.hairlounge.mirae.domain.product.dto.SkuStatusRequest;
import com.hairlounge.mirae.domain.product.dto.SkuUpdateRequest;
import com.hairlounge.mirae.domain.product.mapper.ProductCategoryMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductInsertParam;
import com.hairlounge.mirae.domain.product.mapper.ProductMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductRow;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuInsertParam;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuRow;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 *   <li>옵션마다 재고 행(0개)을 같은 트랜잭션에서 만든다 ({@link InventoryCommandService#openStock}, T05-01) — 옵션 추가도 같다</li>
 * </ul>
 *
 * <p><b>수정·판매상태·삭제·옵션 규칙</b> (T03-03 — F-PRD-04~06)</p>
 * <ul>
 *   <li>모든 변경은 먼저 상품 행을 잠근다({@code lockForUpdate}) — 같은 상품의 동시 변경을 한 줄로 세워
 *       "옵션 최소 1개"·"옵션명 중복 금지"를 지킨다. 없거나 삭제된 상품은 404</li>
 *   <li>상품코드·옵션 코드는 바꾸지 않는다. 다른 사용 안 함 카테고리로는 옮길 수 없다 (지금 카테고리는 그대로 둘 수 있다)</li>
 *   <li>옵션 추가: 옵션명 필수, 옵션명 없는 기본 옵션이 남아 있으면 409 {@code PRODUCT_OPTION_NAME_REQUIRED}(먼저 이름을 붙인다),
 *       코드는 {@code 상품코드-(상품의 마지막 순번 + 1)}, 정렬은 맨 뒤</li>
 *   <li>옵션 수정: 옵션명은 상품의 유일한 옵션일 때만 비울 수 있다</li>
 *   <li>삭제는 논리 삭제. 마지막 남은 옵션은 옵션만 삭제할 수 없다 409 {@code PRODUCT_SKU_REQUIRED}.
 *       재고가 남은 상품·옵션은 삭제 불가 409 {@code PRODUCT_HAS_STOCK} — 재고 행을 잠근 뒤 확인한다
 *       ({@link InventoryCommandService#ensureNoStock}, T05-01)</li>
 * </ul>
 *
 * <p><b>감사 로그</b> (T08-01b, 규칙: docs/menus/M09-system.md 1.1): 모든 변경을 업무와 같은 트랜잭션으로 남긴다 — 한 요청 한 줄.
 * 상품({@code PRODUCT}): 등록(옵션 목록 포함)·수정(바뀐 항목, 메모는 바뀜만)·판매상태 일괄(실제로 바뀐 옵션 수, 0개면 없음)·삭제.
 * 옵션({@code PRODUCT_SKU}): 추가·수정(옵션명·매입가·판매가·안전재고·정렬)·판매상태·삭제. 바뀐 것이 없으면 기록하지 않는다.
 * 금액은 {@code compareTo} 로 비교한다(10000 과 10000.00 은 같음 — {@link AuditChanges}). 애플리케이션 로그도 그대로 남긴다.</p>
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
    private final InventoryCommandService inventoryService;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public ProductCommandService(ProductMapper productMapper, ProductSkuMapper skuMapper,
                                 ProductCategoryMapper categoryMapper, ProductQueryService queryService,
                                 InventoryCommandService inventoryService, AuditLogger auditLogger, Clock clock) {
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
        this.categoryMapper = categoryMapper;
        this.queryService = queryService;
        this.inventoryService = inventoryService;
        this.auditLogger = auditLogger;
        this.clock = clock;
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
                ProductSkuInsertParam sku = new ProductSkuInsertParam(product.getProductId(), d.code, d.optionName, d.purchasePrice,
                        d.salePrice, d.safetyStock, i, actorId);
                skuMapper.insert(sku);
                // 옵션마다 재고 행 1개 (수량 0) — 같은 트랜잭션 (T05-01)
                inventoryService.openStock(sku.getSkuId(), actorId);
            }
        } catch (DuplicateKeyException e) {
            // 위의 확인과 등록 사이에 같은 코드·옵션명이 먼저 등록된 경우 (동시 요청).
            // 이미 실패한 트랜잭션에서는 다시 조회할 수 없어 제약 이름으로 구분한다 (S-011)
            throw new BusinessException(violates(e, OPTION_UNIQUE_INDEX)
                    ? ErrorCode.PRODUCT_OPTION_DUPLICATED : ErrorCode.PRODUCT_CODE_DUPLICATED);
        }
        // 한 요청 한 줄 — 옵션은 상품 기록 안의 목록으로 (2026-12-08 결정 5)
        auditLogger.record(actorId, AuditAction.CREATE, AuditTargetType.PRODUCT, product.getProductId(),
                identifyProduct(productCode, request.productName().trim())
                        .value("categoryCode", category.categoryCode())
                        .value("skus", drafts.stream().map(ProductCommandService::skuSummary).toList()));
        log.info("상품 등록: productId={}, code={}, skus={}, by={}", product.getProductId(), productCode, drafts.size(), actorId);
        return queryService.detail(product.getProductId(), true);
    }

    // ===== 상품 수정 · 판매상태 · 삭제 (T03-03) =====

    /**
     * 상품 공통 정보를 수정한다 (상품코드 제외).
     *
     * @throws BusinessException 404 상품·카테고리 없음 / 400 다른 사용 안 함 카테고리로 이동
     */
    public ProductResponse update(long actorId, long productId, ProductUpdateRequest request) {
        lockProduct(productId);
        ProductRow current = productMapper.findById(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        String categoryName = current.categoryName();
        if (request.categoryId() != current.categoryId()) {
            ProductCategoryResponse category = categoryMapper.findById(request.categoryId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
            if (!category.active()) {
                throw invalid("categoryId", "사용하지 않는 카테고리로는 옮길 수 없습니다.");
            }
            categoryName = category.categoryName();
        }
        String productName = request.productName().trim();
        String brand = blankToNull(request.brand());
        String spec = blankToNull(request.spec());
        String memo = blankToNull(request.memo());
        productMapper.update(productId, request.categoryId(), productName, brand, spec, request.unit(), memo, now(), actorId);

        // 바뀐 항목만 전·후 (카테고리는 이름으로, 메모는 바뀌었음만) — 아무것도 바뀌지 않았으면 기록하지 않는다
        AuditChanges changes = identifyProduct(current.productCode(), current.productName())
                .change("categoryName", current.categoryName(), categoryName)
                .change("productName", current.productName(), productName)
                .change("brand", current.brand(), brand)
                .change("spec", current.spec(), spec)
                .change("unit", current.unit(), request.unit())
                .changeHidden("memo", current.memo(), memo);
        if (changes.hasChanges()) {
            auditLogger.record(actorId, AuditAction.UPDATE, AuditTargetType.PRODUCT, productId, changes);
        }
        log.info("상품 수정: productId={}, by={}", productId, actorId);
        return queryService.detail(productId, true);
    }

    /**
     * 상품의 모든 옵션을 판매중지 또는 판매재개한다.
     *
     * @throws BusinessException 404 상품 없음
     */
    public ProductResponse changeStatus(long actorId, long productId, SkuStatusRequest request) {
        String productCode = lockProduct(productId);
        // 실제로 상태가 바뀌는 옵션 — 상태가 둘뿐이라 바뀌는 옵션의 이전 상태는 모두 같다
        List<ProductSkuRow> switching = skuMapper.findByProductIds(List.of(productId)).stream()
                .filter(sku -> sku.status() != request.status()).toList();
        int changed = skuMapper.updateStatusByProduct(productId, request.status(), now(), actorId);
        if (!switching.isEmpty()) {
            auditLogger.record(actorId, AuditAction.UPDATE, AuditTargetType.PRODUCT, productId,
                    identifyProduct(productId, productCode)
                            .change("status", switching.getFirst().status(), request.status())
                            .value("skuCount", switching.size()));
        }
        log.info("상품 판매상태 변경: productId={}, status={}, skus={}, by={}", productId, request.status(), changed, actorId);
        return queryService.detail(productId, true);
    }

    /**
     * 상품과 그 옵션을 논리 삭제한다. 코드는 남아 다시 쓰이지 않는다.
     *
     * @throws BusinessException 404 상품 없음 / 409 {@code PRODUCT_HAS_STOCK} 재고가 남은 옵션이 있음
     */
    public void delete(long actorId, long productId) {
        String productCode = lockProduct(productId);
        // 남은 옵션 모두의 재고가 0 이어야 한다 (재고 행을 잠근 뒤 확인 — T05-01)
        List<ProductSkuRow> skus = skuMapper.findByProductIds(List.of(productId));
        inventoryService.ensureNoStock(skus.stream().map(ProductSkuRow::skuId).toList());
        AuditChanges detail = identifyProduct(productId, productCode).value("skuCount", skus.size());
        OffsetDateTime now = now();
        skuMapper.softDeleteByProduct(productId, now, actorId);
        productMapper.softDelete(productId, now, actorId);
        auditLogger.record(actorId, AuditAction.DELETE, AuditTargetType.PRODUCT, productId, detail);
        log.info("상품 삭제: productId={}, code={}, by={}", productId, productCode, actorId);
    }

    // ===== 옵션 추가 · 수정 · 판매상태 · 삭제 (T03-03) =====

    /**
     * 상품에 옵션을 추가한다.
     *
     * @return 새 옵션 ID 와 갱신된 상품 상세
     * @throws BusinessException 404 상품 없음 / 400 옵션명 없음·코드 길이 초과 / 409 기본 옵션 이름 없음·옵션명·코드 중복
     */
    public ProductSkuCreated addSku(long actorId, long productId, SkuCreateRequest request) {
        String productCode = lockProduct(productId);
        List<ProductSkuRow> skus = skuMapper.findByProductIds(List.of(productId));
        String optionName = blankToNull(request.optionName());
        if (optionName == null) {
            throw invalid("optionName", "옵션을 추가하려면 옵션명을 입력해 주세요.");
        }
        if (skus.stream().anyMatch(sku -> sku.optionName() == null)) {
            throw new BusinessException(ErrorCode.PRODUCT_OPTION_NAME_REQUIRED);
        }
        if (hasOptionName(skus, optionName, null)) {
            throw new BusinessException(ErrorCode.PRODUCT_OPTION_DUPLICATED, "이 상품에 같은 이름의 옵션이 이미 있습니다: " + optionName);
        }
        String skuCode = request.skuCode() != null ? checkedManualSkuCode(request.skuCode()) : nextSkuCode(productId, productCode);
        int sortOrder = skus.stream().mapToInt(ProductSkuRow::sortOrder).max().orElse(-1) + 1;

        ProductSkuInsertParam param = new ProductSkuInsertParam(productId, skuCode, optionName,
                request.purchasePrice() == null ? BigDecimal.ZERO : request.purchasePrice(), request.salePrice(),
                request.safetyStock() == null ? 0 : request.safetyStock(), sortOrder, actorId);
        try {
            skuMapper.insert(param);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(violates(e, OPTION_UNIQUE_INDEX)
                    ? ErrorCode.PRODUCT_OPTION_DUPLICATED : ErrorCode.PRODUCT_CODE_DUPLICATED);
        }
        // 새 옵션의 재고 행 (수량 0) — 같은 트랜잭션 (T05-01)
        inventoryService.openStock(param.getSkuId(), actorId);
        auditLogger.record(actorId, AuditAction.CREATE, AuditTargetType.PRODUCT_SKU, param.getSkuId(),
                identifySku(skuCode, productCode, optionName)
                        .value("purchasePrice", param.getPurchasePrice())
                        .value("salePrice", param.getSalePrice())
                        .value("safetyStock", param.getSafetyStock()));
        log.info("옵션 추가: productId={}, skuId={}, code={}, by={}", productId, param.getSkuId(), skuCode, actorId);
        return new ProductSkuCreated(param.getSkuId(), queryService.detail(productId, true));
    }

    /**
     * 옵션을 수정한다 (옵션 코드·판매 상태 제외).
     *
     * @throws BusinessException 404 상품·옵션 없음 / 400 옵션이 2개 이상인데 옵션명 비움 / 409 옵션명 중복
     */
    public ProductResponse updateSku(long actorId, long productId, long skuId, SkuUpdateRequest request) {
        String productCode = lockProduct(productId);
        List<ProductSkuRow> skus = skuMapper.findByProductIds(List.of(productId));
        ProductSkuRow before = findSku(skus, skuId);
        String optionName = blankToNull(request.optionName());
        if (optionName == null && skus.size() > 1) {
            throw invalid("optionName", "옵션이 2개 이상인 상품은 옵션명을 비울 수 없습니다.");
        }
        if (optionName != null && hasOptionName(skus, optionName, skuId)) {
            throw new BusinessException(ErrorCode.PRODUCT_OPTION_DUPLICATED, "이 상품에 같은 이름의 옵션이 이미 있습니다: " + optionName);
        }
        try {
            skuMapper.update(skuId, optionName, request.purchasePrice(), request.salePrice(), request.safetyStock(),
                    request.sortOrder(), now(), actorId);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.PRODUCT_OPTION_DUPLICATED);
        }
        // 매입가·판매가 변경이 핵심 — 바뀐 항목만 전·후, 아무것도 바뀌지 않았으면 기록하지 않는다
        AuditChanges changes = identifySku(before.skuCode(), productCode, before.optionName())
                .change("optionName", before.optionName(), optionName)
                .change("purchasePrice", before.purchasePrice(), request.purchasePrice())
                .change("salePrice", before.salePrice(), request.salePrice())
                .change("safetyStock", before.safetyStock(), request.safetyStock())
                .change("sortOrder", before.sortOrder(), request.sortOrder());
        if (changes.hasChanges()) {
            auditLogger.record(actorId, AuditAction.UPDATE, AuditTargetType.PRODUCT_SKU, skuId, changes);
        }
        log.info("옵션 수정: productId={}, skuId={}, by={}", productId, skuId, actorId);
        return queryService.detail(productId, true);
    }

    /**
     * 옵션 하나를 판매중지 또는 판매재개한다.
     *
     * @throws BusinessException 404 상품·옵션 없음
     */
    public ProductResponse changeSkuStatus(long actorId, long productId, long skuId, SkuStatusRequest request) {
        String productCode = lockProduct(productId);
        ProductSkuRow before = findSku(skuMapper.findByProductIds(List.of(productId)), skuId);
        skuMapper.updateStatus(skuId, request.status(), now(), actorId);
        if (before.status() != request.status()) {
            auditLogger.record(actorId, AuditAction.UPDATE, AuditTargetType.PRODUCT_SKU, skuId,
                    identifySku(before.skuCode(), productCode, before.optionName())
                            .change("status", before.status(), request.status()));
        }
        log.info("옵션 판매상태 변경: productId={}, skuId={}, status={}, by={}", productId, skuId, request.status(), actorId);
        return queryService.detail(productId, true);
    }

    /**
     * 옵션을 논리 삭제한다. 옵션명은 다시 쓸 수 있고 코드는 다시 쓰이지 않는다.
     *
     * @throws BusinessException 404 상품·옵션 없음 / 409 {@code PRODUCT_SKU_REQUIRED} 마지막 옵션 / 409 {@code PRODUCT_HAS_STOCK} 재고 남음
     */
    public void deleteSku(long actorId, long productId, long skuId) {
        String productCode = lockProduct(productId);
        List<ProductSkuRow> skus = skuMapper.findByProductIds(List.of(productId));
        ProductSkuRow target = findSku(skus, skuId);
        if (skus.size() <= 1) {
            throw new BusinessException(ErrorCode.PRODUCT_SKU_REQUIRED);
        }
        inventoryService.ensureNoStock(List.of(skuId));
        skuMapper.softDelete(skuId, now(), actorId);
        auditLogger.record(actorId, AuditAction.DELETE, AuditTargetType.PRODUCT_SKU, skuId,
                identifySku(target.skuCode(), productCode, target.optionName()));
        log.info("옵션 삭제: productId={}, skuId={}, code={}, by={}", productId, skuId, target.skuCode(), actorId);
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

    /** 직접 입력한 옵션 코드 — 이미 쓰였으면(삭제된 옵션 포함) 409 */
    private String checkedManualSkuCode(String skuCode) {
        if (skuMapper.existsByCode(skuCode)) {
            throw new BusinessException(ErrorCode.PRODUCT_CODE_DUPLICATED, "이미 사용 중인 옵션 코드입니다: " + skuCode);
        }
        return skuCode;
    }

    /** 옵션 추가용 코드 채번 — 상품의 마지막 순번을 DB 에서 올리며 아직 쓰이지 않은 코드를 찾는다 */
    private String nextSkuCode(long productId, String productCode) {
        for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
            String code = productCode + "-" + String.format("%02d", productMapper.nextSkuSeq(productId));
            if (code.length() > MAX_SKU_CODE_LENGTH) {
                throw invalid("skuCode", "상품코드가 길어 옵션 코드를 만들 수 없습니다. 옵션 코드를 직접 입력해 주세요.");
            }
            if (!skuMapper.existsByCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("옵션 코드 자동 채번 실패: 상품 " + productCode);
    }

    /** 기본 옵션(옵션명·코드 없음)이 있어 상품코드를 옵션 코드로도 쓰는가 */
    private static boolean needsProductCodeAsSkuCode(List<SkuDraft> drafts) {
        return drafts.stream().anyMatch(d -> d.optionName == null && d.code == null);
    }

    // ===== 도우미 =====

    /** 상품 행을 잠그고 상품코드를 돌려준다 — 없거나 삭제됐으면 404 */
    private String lockProduct(long productId) {
        return productMapper.lockForUpdate(productId).orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
    }

    // ===== 감사 로그 상세 도우미 (T08-01b) =====

    /** 상품 식별 정보 — 상품코드·상품명 (삭제된 뒤에도 알아볼 수 있게) */
    private static AuditChanges identifyProduct(String productCode, String productName) {
        return AuditChanges.create().target("productCode", productCode).target("productName", productName);
    }

    /** 상품 식별 정보 — 이름은 지금 행에서 읽는다 (잠근 뒤라 바뀌지 않음) */
    private AuditChanges identifyProduct(long productId, String productCode) {
        return identifyProduct(productCode, productMapper.findById(productId).map(ProductRow::productName).orElse(null));
    }

    /** 옵션 식별 정보 — 옵션 코드·상품코드·옵션명(기본 옵션은 없음) */
    private static AuditChanges identifySku(String skuCode, String productCode, String optionName) {
        return AuditChanges.create().target("skuCode", skuCode).target("productCode", productCode).target("optionName", optionName);
    }

    /** 상품 등록 기록의 옵션 한 줄 — 코드·옵션명·매입가·판매가 (옵션명 없는 기본 옵션은 이름 칸 없음) */
    private static Map<String, Object> skuSummary(SkuDraft d) {
        Map<String, Object> sku = new LinkedHashMap<>();
        sku.put("skuCode", d.code);
        if (d.optionName != null) {
            sku.put("optionName", d.optionName);
        }
        sku.put("purchasePrice", d.purchasePrice);
        sku.put("salePrice", d.salePrice);
        return sku;
    }

    /** 상품의 옵션 중 하나 — 없거나(삭제·다른 상품의 옵션 포함) 404 */
    private static ProductSkuRow findSku(List<ProductSkuRow> skus, long skuId) {
        return skus.stream().filter(sku -> sku.skuId() == skuId).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_SKU_NOT_FOUND));
    }

    /** 이 상품에 같은 옵션명(대소문자 무시)이 있는가 — 수정할 때는 자기 자신을 뺀다 */
    private static boolean hasOptionName(List<ProductSkuRow> skus, String optionName, Long excludeSkuId) {
        return skus.stream()
                .filter(sku -> excludeSkuId == null || sku.skuId() != excludeSkuId)
                .anyMatch(sku -> sku.optionName() != null && sku.optionName().equalsIgnoreCase(optionName));
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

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
