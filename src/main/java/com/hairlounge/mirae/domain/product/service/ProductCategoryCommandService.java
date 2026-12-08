package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.dto.ProductCategoryCreateRequest;
import com.hairlounge.mirae.domain.product.dto.ProductCategoryResponse;
import com.hairlounge.mirae.domain.product.dto.ProductCategoryUpdateRequest;
import com.hairlounge.mirae.domain.product.mapper.ProductCategoryInsertParam;
import com.hairlounge.mirae.domain.product.mapper.ProductCategoryMapper;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * 상품 카테고리 등록·수정·삭제 (관리자). (T03-01 — F-PRD-01, 설계: docs/menus/M03-product.md 3.1)
 *
 * <p><b>업무 규칙</b></p>
 * <ul>
 *   <li>코드 중복 409 {@code CATEGORY_CODE_DUPLICATED}, 이름 중복 409 {@code CATEGORY_NAME_DUPLICATED} (수정 시 자기 이름은 허용)</li>
 *   <li>코드는 등록 후 바꾸지 않는다 — 상품코드 접두어(PRM-0001)라 바꾸면 기존 상품코드와 어긋난다 (2026-12-03 사용자 결정)</li>
 *   <li>삭제는 실제 삭제이며, 연결된 상품이 하나라도 있으면(<b>삭제된 상품 포함</b> — 이력 보존용 FK) 409 {@code CATEGORY_IN_USE}.
 *       숨기려면 사용 안 함({@code active=false})으로 바꾼다</li>
 *   <li>사전 확인을 통과한 뒤 동시 요청으로 DB 제약에 걸려도 공통 409 가 아니라 위 도메인 코드로 응답한다
 *       (PostgreSQL 은 오류 후 같은 트랜잭션에서 다시 조회할 수 없어, 위반한 제약 이름으로 어느 쪽인지 구분한다)</li>
 * </ul>
 *
 * <p><b>감사 로그</b> (T08-01b): 등록·수정·삭제를 업무와 같은 트랜잭션으로 {@code PRODUCT_CATEGORY} 에 남긴다 — 수정은 바뀐 항목
 * (이름·정렬 순서·사용 여부)만 전·후, 바뀐 것이 없으면 기록하지 않는다. 애플리케이션 로그도 그대로 남긴다.</p>
 */
@Service
@Transactional
public class ProductCategoryCommandService {

    private static final Logger log = LoggerFactory.getLogger(ProductCategoryCommandService.class);

    /** 코드 유일 제약 이름 (V3) — 동시 등록 충돌이 코드 때문인지 구분하는 데 쓴다 */
    static final String CODE_UNIQUE_CONSTRAINT = "uk_product_category_code";

    private final ProductCategoryMapper categoryMapper;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public ProductCategoryCommandService(ProductCategoryMapper categoryMapper, AuditLogger auditLogger, Clock clock) {
        this.categoryMapper = categoryMapper;
        this.auditLogger = auditLogger;
        this.clock = clock;
    }

    /**
     * 카테고리를 등록한다.
     *
     * @param actorId 등록하는 관리자 ID
     * @return 등록된 카테고리 상세
     * @throws BusinessException 409 코드·이름 중복
     */
    public ProductCategoryResponse create(long actorId, ProductCategoryCreateRequest request) {
        String name = request.categoryName().trim();
        if (categoryMapper.existsByCode(request.categoryCode())) {
            throw new BusinessException(ErrorCode.CATEGORY_CODE_DUPLICATED);
        }
        if (categoryMapper.existsByName(name, null)) {
            throw new BusinessException(ErrorCode.CATEGORY_NAME_DUPLICATED);
        }
        ProductCategoryInsertParam param =
                new ProductCategoryInsertParam(request.categoryCode(), name, request.sortOrder(), actorId);
        try {
            categoryMapper.insert(param);
        } catch (DuplicateKeyException e) {
            // 위의 확인과 등록 사이에 같은 코드·이름이 먼저 등록된 경우 (동시 요청)
            throw new BusinessException(violates(e, CODE_UNIQUE_CONSTRAINT)
                    ? ErrorCode.CATEGORY_CODE_DUPLICATED : ErrorCode.CATEGORY_NAME_DUPLICATED);
        }
        auditLogger.record(actorId, AuditAction.CREATE, AuditTargetType.PRODUCT_CATEGORY, param.getCategoryId(),
                identify(request.categoryCode(), name).value("sortOrder", request.sortOrder()));
        log.info("카테고리 등록: categoryId={}, code={}, by={}", param.getCategoryId(), request.categoryCode(), actorId);
        return findCategory(param.getCategoryId());
    }

    /**
     * 카테고리의 이름·정렬 순서·사용 여부를 바꾼다 (코드는 그대로).
     *
     * @throws BusinessException 404 없음 / 409 이름 중복
     */
    public ProductCategoryResponse update(long actorId, long categoryId, ProductCategoryUpdateRequest request) {
        ProductCategoryResponse before = findCategory(categoryId);
        String name = request.categoryName().trim();
        if (categoryMapper.existsByName(name, categoryId)) {
            throw new BusinessException(ErrorCode.CATEGORY_NAME_DUPLICATED);
        }
        try {
            categoryMapper.update(categoryId, name, request.sortOrder(), request.active(), OffsetDateTime.now(clock), actorId);
        } catch (DuplicateKeyException e) {
            // 확인과 수정 사이에 다른 카테고리가 같은 이름으로 바뀐 경우 (동시 요청)
            throw new BusinessException(ErrorCode.CATEGORY_NAME_DUPLICATED);
        }
        // 바뀐 항목만 전·후 — 아무것도 바뀌지 않았으면 기록하지 않는다 (T08-01 규칙)
        AuditChanges changes = identify(before.categoryCode(), before.categoryName())
                .change("categoryName", before.categoryName(), name)
                .change("sortOrder", before.sortOrder(), request.sortOrder())
                .change("active", before.active(), request.active());
        if (changes.hasChanges()) {
            auditLogger.record(actorId, AuditAction.UPDATE, AuditTargetType.PRODUCT_CATEGORY, categoryId, changes);
        }
        log.info("카테고리 수정: categoryId={}, active={}, by={}", categoryId, request.active(), actorId);
        return findCategory(categoryId);
    }

    /**
     * 카테고리를 삭제한다 (연결된 상품이 없을 때만).
     *
     * @throws BusinessException 404 없음 / 409 {@code CATEGORY_IN_USE}
     */
    public void delete(long actorId, long categoryId) {
        ProductCategoryResponse target = findCategory(categoryId);
        if (categoryMapper.countAllProducts(categoryId) > 0) {
            throw new BusinessException(ErrorCode.CATEGORY_IN_USE);
        }
        try {
            categoryMapper.delete(categoryId);
        } catch (DataIntegrityViolationException e) {
            // 확인과 삭제 사이에 상품이 등록된 경우 — 외래키(fk_product_category)가 막는다
            throw new BusinessException(ErrorCode.CATEGORY_IN_USE);
        }
        // 실제 삭제라 행이 사라진다 — 코드·이름을 상세에 남겨 나중에도 알아볼 수 있게
        auditLogger.record(actorId, AuditAction.DELETE, AuditTargetType.PRODUCT_CATEGORY, categoryId,
                identify(target.categoryCode(), target.categoryName()));
        log.info("카테고리 삭제: categoryId={}, code={}, by={}", categoryId, target.categoryCode(), actorId);
    }

    /** 감사 로그 대상 식별 정보 — 카테고리 코드·이름 */
    private static AuditChanges identify(String categoryCode, String categoryName) {
        return AuditChanges.create().target("categoryCode", categoryCode).target("categoryName", categoryName);
    }

    private ProductCategoryResponse findCategory(long categoryId) {
        return categoryMapper.findById(categoryId).orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
    }

    /** DB 오류 메시지에 이 제약 이름이 있는가 (PostgreSQL 은 위반한 제약 이름을 메시지에 담는다) */
    private static boolean violates(DuplicateKeyException e, String constraintName) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.contains(constraintName);
    }
}
