package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.inventory.service.InventoryCommandService;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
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
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link ProductCommandService} 단위 테스트 — 상품 등록(T03-02), 수정·판매상태·삭제·옵션(T03-03),
 * 옵션 재고 행 생성·재고 있는 상품 삭제 금지(T05-01). Mapper·조회 서비스·재고 서비스는 Mock, 고정 시계.
 */
class ProductCommandServiceTest {

    private static final long ACTOR = 1L;
    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.UTC);

    private final ProductMapper productMapper = mock(ProductMapper.class);
    private final ProductSkuMapper skuMapper = mock(ProductSkuMapper.class);
    private final ProductCategoryMapper categoryMapper = mock(ProductCategoryMapper.class);
    private final ProductQueryService queryService = mock(ProductQueryService.class);
    private final InventoryCommandService inventoryService = mock(InventoryCommandService.class);
    private final AuditLogger auditLogger = mock(AuditLogger.class);
    private final ProductCommandService service = new ProductCommandService(productMapper, skuMapper, categoryMapper, queryService,
            inventoryService, auditLogger, java.time.Clock.fixed(T.toInstant(), ZoneOffset.UTC));

    @BeforeEach
    void defaults() {
        given(categoryMapper.findById(2L)).willReturn(Optional.of(category(true)));
        // MyBatis 가 생성된 ID 를 채우는 동작을 흉내 낸다 (Mock 은 채우지 않음 → S-031)
        willAnswer(inv -> {
            inv.<ProductInsertParam>getArgument(0).setProductId(15L);
            return 1;
        }).given(productMapper).insert(any());
        // 옵션 ID 는 등록 순서대로 70, 71, 72 … (옵션마다 재고 행이 만들어지는지 ID 로 확인)
        AtomicLong nextSkuId = new AtomicLong(70L);
        willAnswer(inv -> {
            inv.<ProductSkuInsertParam>getArgument(0).setSkuId(nextSkuId.getAndIncrement());
            return 1;
        }).given(skuMapper).insert(any());
        given(queryService.detail(15L, true)).willReturn(mock(ProductResponse.class));
    }

    // ===== 정상 등록 · 자동 채번 =====

    @Test
    @DisplayName("옵션 3개·코드 미입력: 상품코드 CLR-0001, 옵션 코드 -01~-03, 순번 3 저장, 정렬 순서 = 입력 순서, 상세(매입가 포함) 반환 (시나리오 1·4)")
    void createWithOptions() {
        given(categoryMapper.nextProductSeq(2L)).willReturn(1);

        ProductResponse result = service.create(ACTOR, request(null, sku(null, "6N"), sku(null, "7N"), sku(null, " 8N ")));

        ProductInsertParam product = capturedProduct();
        assertThat(product.getProductCode()).isEqualTo("CLR-0001");
        assertThat(product.getLastSkuSeq()).isEqualTo(3);
        assertThat(product.getCreatedBy()).isEqualTo(ACTOR);
        List<ProductSkuInsertParam> skus = capturedSkus(3);
        assertThat(skus).extracting(ProductSkuInsertParam::getSkuCode).containsExactly("CLR-0001-01", "CLR-0001-02", "CLR-0001-03");
        assertThat(skus).extracting(ProductSkuInsertParam::getOptionName).containsExactly("6N", "7N", "8N");
        assertThat(skus).extracting(ProductSkuInsertParam::getSortOrder).containsExactly(0, 1, 2);
        assertThat(skus).extracting(ProductSkuInsertParam::getProductId).containsOnly(15L);
        assertThat(result).isSameAs(queryService.detail(15L, true));
    }

    @Test
    @DisplayName("등록: 옵션을 하나 넣을 때마다 그 옵션의 재고 행(0개)을 만든다 — 옵션 등록 직후, 같은 트랜잭션 (T05-01)")
    void createOpensStockPerSku() {
        given(categoryMapper.nextProductSeq(2L)).willReturn(1);

        service.create(ACTOR, request(null, sku(null, "6N"), sku(null, "7N")));

        InOrder order = inOrder(skuMapper, inventoryService);
        order.verify(skuMapper).insert(any());
        order.verify(inventoryService).openStock(70L, ACTOR);
        order.verify(skuMapper).insert(any());
        order.verify(inventoryService).openStock(71L, ACTOR);
        verify(inventoryService, times(2)).openStock(anyLong(), anyLong());
    }

    @Test
    @DisplayName("등록: 코드 중복으로 옵션 등록이 실패하면 재고 행을 만들지 않는다 (409, 트랜잭션 전체 롤백)")
    void createDuplicateOpensNoStock() {
        given(categoryMapper.nextProductSeq(2L)).willReturn(1);
        willThrow(new DuplicateKeyException("uk_product_sku_code")).given(skuMapper).insert(any());

        expect(() -> service.create(ACTOR, request(null, sku(null, "6N"))), ErrorCode.PRODUCT_CODE_DUPLICATED);
        verify(inventoryService, never()).openStock(anyLong(), anyLong());
    }

    @Test
    @DisplayName("옵션 없는 상품(옵션명 없는 1개): 기본 옵션 코드 = 상품코드, 순번 0, 빈 매입가·안전재고는 0, 상품명·브랜드 공백 정리")
    void createDefaultSku() {
        given(categoryMapper.nextProductSeq(2L)).willReturn(7);

        service.create(ACTOR, new ProductCreateRequest(null, 2L, "  커트 가위 ", "  ", " XX ", ProductUnit.EA, "",
                List.of(new SkuCreateRequest(null, "  ", null, new BigDecimal("89000"), null))));

        ProductInsertParam product = capturedProduct();
        assertThat(product.getProductCode()).isEqualTo("CLR-0007");
        assertThat(product.getProductName()).isEqualTo("커트 가위");
        assertThat(product.getBrand()).isNull();
        assertThat(product.getSpec()).isEqualTo("XX");
        assertThat(product.getMemo()).isNull();
        assertThat(product.getLastSkuSeq()).isZero();
        ProductSkuInsertParam sku = capturedSkus(1).getFirst();
        assertThat(sku.getSkuCode()).isEqualTo("CLR-0007");
        assertThat(sku.getOptionName()).isNull();
        assertThat(sku.getPurchasePrice()).isEqualByComparingTo("0");
        assertThat(sku.getSafetyStock()).isZero();
    }

    @Test
    @DisplayName("자동 채번이 이미 쓰인 코드(직접 입력·삭제된 상품)와 겹치면 다음 번호로 건너뛴다 — 상품·옵션 모두")
    void autoCodeSkipsTaken() {
        given(categoryMapper.nextProductSeq(2L)).willReturn(1, 2);
        given(productMapper.existsByCode("CLR-0001")).willReturn(true);
        given(skuMapper.existsByCode("CLR-0002-01")).willReturn(true);

        service.create(ACTOR, request(null, sku(null, "6N"), sku(null, "7N")));

        assertThat(capturedProduct().getProductCode()).isEqualTo("CLR-0002");
        assertThat(capturedSkus(2)).extracting(ProductSkuInsertParam::getSkuCode).containsExactly("CLR-0002-02", "CLR-0002-03");
        assertThat(capturedProduct().getLastSkuSeq()).isEqualTo(3);
    }

    @Test
    @DisplayName("기본 옵션 상품은 상품코드가 옵션 코드로도 비어 있어야 채번한다 (다른 옵션이 그 코드를 쓰고 있으면 건너뜀)")
    void autoCodeChecksDefaultSkuCode() {
        given(categoryMapper.nextProductSeq(2L)).willReturn(1, 2);
        given(skuMapper.existsByCode("CLR-0001")).willReturn(true);

        service.create(ACTOR, request(null, sku(null, null)));

        assertThat(capturedProduct().getProductCode()).isEqualTo("CLR-0002");
    }

    @Test
    @DisplayName("직접 입력한 코드: 상품코드·옵션 코드를 그대로 쓰고, 코드 없는 옵션만 채번하며 직접 입력한 코드는 피한다 (카테고리 번호는 쓰지 않음)")
    void manualCodes() {
        service.create(ACTOR, request("MY-PERM", sku("MY-PERM-02", "A"), sku(null, "B")));

        assertThat(capturedProduct().getProductCode()).isEqualTo("MY-PERM");
        assertThat(capturedSkus(2)).extracting(ProductSkuInsertParam::getSkuCode).containsExactly("MY-PERM-02", "MY-PERM-01");
        verify(categoryMapper, never()).nextProductSeq(anyLong());
    }

    // ===== 업무 규칙 위반 =====

    @Test
    @DisplayName("없는 카테고리 404 / 사용 안 함 카테고리 400(errors[].field=categoryId) — 등록하지 않음")
    void category() {
        given(categoryMapper.findById(9L)).willReturn(Optional.empty());
        given(categoryMapper.findById(3L)).willReturn(Optional.of(new ProductCategoryResponse(3L, "OLD", "옛것", 0, false, 0, T, T)));

        expect(() -> service.create(ACTOR, requestIn(9L)), ErrorCode.CATEGORY_NOT_FOUND);
        assertThatThrownBy(() -> service.create(ACTOR, requestIn(3L)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(f -> f.field()).containsExactly("categoryId");
                });
        verify(productMapper, never()).insert(any());
    }

    @Test
    @DisplayName("옵션이 2개 이상인데 옵션명이 빈 옵션 → 400 errors[].field=skus[1].optionName")
    void optionNameRequired() {
        assertThatThrownBy(() -> service.create(ACTOR, request(null, sku(null, "6N"), sku(null, " "))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(f -> f.field()).containsExactly("skus[1].optionName");
                });
        verify(productMapper, never()).insert(any());
    }

    @Test
    @DisplayName("요청 안 옵션명 중복(7N/7n, 대소문자 무시) → 409 PRODUCT_OPTION_DUPLICATED (시나리오 10)")
    void duplicateOptionNames() {
        expect(() -> service.create(ACTOR, request(null, sku(null, "7N"), sku(null, "7n"))), ErrorCode.PRODUCT_OPTION_DUPLICATED);
        verify(productMapper, never()).insert(any());
    }

    @Test
    @DisplayName("코드 중복 → 409 PRODUCT_CODE_DUPLICATED: 이미 쓰인 상품코드 / 이미 쓰인 옵션 코드 / 요청 안 옵션 코드 중복 (시나리오 3)")
    void duplicateCodes() {
        given(productMapper.existsByCode("USED-1")).willReturn(true);
        given(skuMapper.existsByCode("USED-SKU")).willReturn(true);

        expect(() -> service.create(ACTOR, request("USED-1", sku(null, "A"))), ErrorCode.PRODUCT_CODE_DUPLICATED);
        expect(() -> service.create(ACTOR, request("NEW-1", sku("USED-SKU", "A"))), ErrorCode.PRODUCT_CODE_DUPLICATED);
        expect(() -> service.create(ACTOR, request("NEW-1", sku("SAME-1", "A"), sku("SAME-1", "B"))), ErrorCode.PRODUCT_CODE_DUPLICATED);
        verify(productMapper, never()).insert(any());
    }

    @Test
    @DisplayName("직접 입력한 상품코드가 기본 옵션 코드로 이미 쓰였으면 409")
    void manualCodeTakenAsSkuCode() {
        given(skuMapper.existsByCode("NEW-1")).willReturn(true);

        expect(() -> service.create(ACTOR, request("NEW-1", sku(null, null))), ErrorCode.PRODUCT_CODE_DUPLICATED);
    }

    @Test
    @DisplayName("옵션 코드 길이 경계: 16자 상품코드 + 옵션 100개 → 마지막 옵션 코드 -100 은 정확히 20자로 통과")
    void generatedSkuCodeBoundary() {
        String longCode = "ABCDEFGHIJKLMNOP"; // 16자
        SkuCreateRequest[] skus = new SkuCreateRequest[100];
        for (int i = 0; i < 100; i++) {
            skus[i] = sku(null, "옵션" + i);
        }

        service.create(ACTOR, request(longCode, skus));

        List<ProductSkuInsertParam> inserted = capturedSkus(100);
        assertThat(inserted.getLast().getSkuCode()).isEqualTo(longCode + "-100").hasSize(20);
        assertThat(capturedProduct().getLastSkuSeq()).isEqualTo(100);
    }

    @Test
    @DisplayName("옵션 코드가 20자를 넘게 되면(이미 쓰인 코드를 건너뛰다 -1000) → 400 errors[].field=skus[0].skuCode (직접 입력 안내)")
    void generatedSkuCodeTooLong() {
        String longCode = "ABCDEFGHIJKLMNOP";
        given(skuMapper.existsByCode(org.mockito.ArgumentMatchers.argThat(
                code -> code != null && code.startsWith(longCode + "-") && code.length() <= 20))).willReturn(true);

        assertThatThrownBy(() -> service.create(ACTOR, request(longCode, sku(null, "A"))))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrors()).extracting(f -> f.field()).containsExactly("skus[0].skuCode"));
        verify(productMapper, never()).insert(any());
    }

    @Test
    @DisplayName("동시 등록 경쟁: 옵션명 인덱스 위반 → PRODUCT_OPTION_DUPLICATED, 코드 제약 위반 → PRODUCT_CODE_DUPLICATED")
    void raceMapping() {
        given(categoryMapper.nextProductSeq(2L)).willReturn(1);
        willThrow(duplicate("duplicate key value violates unique constraint \"uk_product_sku_option\""))
                .willThrow(duplicate("duplicate key value violates unique constraint \"uk_product_sku_code\""))
                .given(skuMapper).insert(any());
        willThrow(duplicate("duplicate key value violates unique constraint \"uk_product_code\""))
                .given(productMapper).insert(any());

        expect(() -> service.create(ACTOR, request("P-001", sku(null, "A"))), ErrorCode.PRODUCT_CODE_DUPLICATED);
        willAnswer(inv -> {
            inv.<ProductInsertParam>getArgument(0).setProductId(15L);
            return 1;
        }).given(productMapper).insert(any());
        expect(() -> service.create(ACTOR, request("P-002", sku(null, "A"))), ErrorCode.PRODUCT_OPTION_DUPLICATED);
        expect(() -> service.create(ACTOR, request("P-003", sku(null, "A"))), ErrorCode.PRODUCT_CODE_DUPLICATED);
    }

    // ===== 상품 수정 · 판매상태 · 삭제 (T03-03) =====

    @Test
    @DisplayName("상품 수정: 잠근 뒤 수정 — 같은 카테고리면(사용 안 함이어도) 카테고리 조회 없이, 이름·빈 값 정리, 수정 시각·수정자, 상세 반환")
    void updateProduct() {
        lockAs(15L, "CLR-0001");
        given(productMapper.findById(15L)).willReturn(Optional.of(productRow(15L, 2L)));

        ProductResponse result = service.update(ACTOR, 15L,
                new ProductUpdateRequest(2L, " 새 이름 ", " ", "1L", ProductUnit.BOX, null));

        verify(productMapper).update(15L, 2L, "새 이름", null, "1L", ProductUnit.BOX, null, T, ACTOR);
        verify(categoryMapper, never()).findById(anyLong());
        assertThat(result).isSameAs(queryService.detail(15L, true));
    }

    @Test
    @DisplayName("상품 수정: 다른 카테고리로 이동 — 사용 안 함이면 400(categoryId), 없으면 404, 사용 중이면 이동")
    void updateMovesCategory() {
        lockAs(15L, "CLR-0001");
        given(productMapper.findById(15L)).willReturn(Optional.of(productRow(15L, 2L)));
        given(categoryMapper.findById(3L)).willReturn(Optional.of(new ProductCategoryResponse(3L, "OLD", "옛것", 0, false, 0, T, T)));
        given(categoryMapper.findById(9L)).willReturn(Optional.empty());
        given(categoryMapper.findById(4L)).willReturn(Optional.of(new ProductCategoryResponse(4L, "DRY", "드라이", 0, true, 0, T, T)));

        assertThatThrownBy(() -> service.update(ACTOR, 15L, updateIn(3L)))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrors()).extracting(f -> f.field()).containsExactly("categoryId"));
        expect(() -> service.update(ACTOR, 15L, updateIn(9L)), ErrorCode.CATEGORY_NOT_FOUND);
        service.update(ACTOR, 15L, updateIn(4L));
        verify(productMapper, times(1)).update(eq(15L), eq(4L), anyString(), any(), any(), any(), any(), any(), anyLong());
    }

    @Test
    @DisplayName("없거나 삭제된 상품의 수정·판매상태·삭제·옵션 변경 → 404 PRODUCT_NOT_FOUND, 아무것도 바꾸지 않음")
    void missingProduct() {
        given(productMapper.lockForUpdate(99L)).willReturn(Optional.empty());

        expect(() -> service.update(ACTOR, 99L, updateIn(2L)), ErrorCode.PRODUCT_NOT_FOUND);
        expect(() -> service.changeStatus(ACTOR, 99L, new SkuStatusRequest(SkuStatus.STOPPED)), ErrorCode.PRODUCT_NOT_FOUND);
        expect(() -> service.delete(ACTOR, 99L), ErrorCode.PRODUCT_NOT_FOUND);
        expect(() -> service.addSku(ACTOR, 99L, sku(null, "A")), ErrorCode.PRODUCT_NOT_FOUND);
        expect(() -> service.updateSku(ACTOR, 99L, 1L, skuUpdate("A")), ErrorCode.PRODUCT_NOT_FOUND);
        expect(() -> service.deleteSku(ACTOR, 99L, 1L), ErrorCode.PRODUCT_NOT_FOUND);
        verify(productMapper, never()).update(anyLong(), anyLong(), any(), any(), any(), any(), any(), any(), anyLong());
        verify(skuMapper, never()).updateStatusByProduct(anyLong(), any(), any(), anyLong());
        verify(productMapper, never()).softDelete(anyLong(), any(), anyLong());
        verify(skuMapper, never()).insert(any());
        verifyNoInteractions(inventoryService);
    }

    @Test
    @DisplayName("상품 판매중지: 모든 옵션에 같은 상태·시각·수정자 / 상품 삭제: 옵션과 상품을 같은 시각으로 논리 삭제")
    void changeStatusAndDelete() {
        lockAs(15L, "CLR-0001");

        service.changeStatus(ACTOR, 15L, new SkuStatusRequest(SkuStatus.STOPPED));
        service.delete(ACTOR, 15L);

        verify(skuMapper).updateStatusByProduct(15L, SkuStatus.STOPPED, T, ACTOR);
        verify(skuMapper).softDeleteByProduct(15L, T, ACTOR);
        verify(productMapper).softDelete(15L, T, ACTOR);
    }

    // ===== 옵션 (T03-03) =====

    @Test
    @DisplayName("옵션 추가: 코드 = 상품코드-(상품 순번+1), 이미 쓰인 코드는 건너뜀, 정렬은 맨 뒤, 빈 매입가·안전재고 0, 새 옵션 ID + 상세 반환")
    void addSku() {
        lockAs(15L, "CLR-0001");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), skuRow(2L, "7N", 4)));
        given(productMapper.nextSkuSeq(15L)).willReturn(3, 4);
        given(skuMapper.existsByCode("CLR-0001-03")).willReturn(true);
        willAnswer(inv -> {
            inv.<ProductSkuInsertParam>getArgument(0).setSkuId(77L);
            return 1;
        }).given(skuMapper).insert(any());

        ProductSkuCreated created = service.addSku(ACTOR, 15L, new SkuCreateRequest(null, " 8N ", null, new BigDecimal("9500"), null));

        ProductSkuInsertParam param = capturedSkus(1).getFirst();
        assertThat(param.getSkuCode()).isEqualTo("CLR-0001-04");
        assertThat(param.getOptionName()).isEqualTo("8N");
        assertThat(param.getSortOrder()).isEqualTo(5);
        assertThat(param.getPurchasePrice()).isEqualByComparingTo("0");
        assertThat(param.getSafetyStock()).isZero();
        assertThat(created.skuId()).isEqualTo(77L);
        assertThat(created.product()).isSameAs(queryService.detail(15L, true));
        // 새 옵션의 재고 행 (T05-01)
        InOrder order = inOrder(skuMapper, inventoryService);
        order.verify(skuMapper).insert(any());
        order.verify(inventoryService).openStock(77L, ACTOR);
    }

    @Test
    @DisplayName("옵션 추가: 직접 입력한 코드는 그대로(순번 안 씀), 이미 쓰였으면 409 PRODUCT_CODE_DUPLICATED")
    void addSkuManualCode() {
        lockAs(15L, "CLR-0001");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0)));
        given(skuMapper.existsByCode("USED-1")).willReturn(true);

        service.addSku(ACTOR, 15L, sku("MY-SKU", "7N"));
        expect(() -> service.addSku(ACTOR, 15L, sku("USED-1", "8N")), ErrorCode.PRODUCT_CODE_DUPLICATED);

        assertThat(capturedSkus(1).getFirst().getSkuCode()).isEqualTo("MY-SKU");
        verify(productMapper, never()).nextSkuSeq(anyLong());
    }

    @Test
    @DisplayName("옵션 추가 거부: 옵션명 없음 400(optionName) / 기본 옵션(옵션명 없음)이 남아 있음 409 PRODUCT_OPTION_NAME_REQUIRED / 옵션명 대소문자 중복 409")
    void addSkuRejected() {
        lockAs(15L, "CLR-0001");
        lockAs(16L, "CLR-0002");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "7N", 0)));
        given(skuMapper.findByProductIds(List.of(16L))).willReturn(List.of(skuRow(2L, null, 0)));

        assertThatThrownBy(() -> service.addSku(ACTOR, 15L, sku(null, "  ")))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrors()).extracting(f -> f.field()).containsExactly("optionName"));
        expect(() -> service.addSku(ACTOR, 16L, sku(null, "A")), ErrorCode.PRODUCT_OPTION_NAME_REQUIRED);
        expect(() -> service.addSku(ACTOR, 15L, sku(null, "7n")), ErrorCode.PRODUCT_OPTION_DUPLICATED);
        verify(skuMapper, never()).insert(any());
    }

    @Test
    @DisplayName("옵션 추가: 채번 코드가 20자를 넘으면 400(skuCode) / 동시 추가 경쟁의 옵션명 인덱스 위반 → PRODUCT_OPTION_DUPLICATED")
    void addSkuCodeTooLongAndRace() {
        lockAs(15L, "ABCDEFGHIJKLMNOP");
        lockAs(16L, "CLR-0002");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "A", 0)));
        given(skuMapper.findByProductIds(List.of(16L))).willReturn(List.of(skuRow(2L, "A", 0)));
        given(productMapper.nextSkuSeq(15L)).willReturn(1000);
        given(productMapper.nextSkuSeq(16L)).willReturn(2);
        willThrow(duplicate("duplicate key value violates unique constraint \"uk_product_sku_option\"")).given(skuMapper).insert(any());

        assertThatThrownBy(() -> service.addSku(ACTOR, 15L, sku(null, "B")))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrors()).extracting(f -> f.field()).containsExactly("skuCode"));
        expect(() -> service.addSku(ACTOR, 16L, sku(null, "B")), ErrorCode.PRODUCT_OPTION_DUPLICATED);
    }

    @Test
    @DisplayName("옵션 수정: 값·시각·수정자를 넘기고, 자기 옵션명의 대소문자만 바꾸는 것은 허용(7n → 7N)")
    void updateSku() {
        lockAs(15L, "CLR-0001");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), skuRow(2L, "7n", 1)));

        service.updateSku(ACTOR, 15L, 2L, new SkuUpdateRequest(" 7N ", new BigDecimal("6500"), new BigDecimal("9900"), 3, 8));

        verify(skuMapper).update(2L, "7N", new BigDecimal("6500"), new BigDecimal("9900"), 3, 8, T, ACTOR);
    }

    @Test
    @DisplayName("옵션 수정 거부: 다른 옵션과 이름 중복 409 / 옵션이 2개 이상인데 옵션명 비움 400 / 다른 상품의(없는) 옵션 404 / 경쟁 → 409")
    void updateSkuRejected() {
        lockAs(15L, "CLR-0001");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), skuRow(2L, "7N", 1)));

        expect(() -> service.updateSku(ACTOR, 15L, 2L, skuUpdate("6n")), ErrorCode.PRODUCT_OPTION_DUPLICATED);
        assertThatThrownBy(() -> service.updateSku(ACTOR, 15L, 2L, skuUpdate(" ")))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrors()).extracting(f -> f.field()).containsExactly("optionName"));
        expect(() -> service.updateSku(ACTOR, 15L, 999L, skuUpdate("8N")), ErrorCode.PRODUCT_SKU_NOT_FOUND);
        verify(skuMapper, never()).update(anyLong(), any(), any(), any(), anyInt(), anyInt(), any(), anyLong());

        willThrow(duplicate("uk_product_sku_option")).given(skuMapper)
                .update(anyLong(), any(), any(), any(), anyInt(), anyInt(), any(), anyLong());
        expect(() -> service.updateSku(ACTOR, 15L, 2L, skuUpdate("8N")), ErrorCode.PRODUCT_OPTION_DUPLICATED);
    }

    @Test
    @DisplayName("옵션 수정: 상품의 유일한 옵션은 옵션명을 비울 수 있다 (기본 옵션으로)")
    void updateOnlySkuToDefault() {
        lockAs(15L, "CLR-0001");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0)));

        service.updateSku(ACTOR, 15L, 1L, skuUpdate(""));

        verify(skuMapper).update(eq(1L), org.mockito.ArgumentMatchers.isNull(), any(), any(), anyInt(), anyInt(), any(), anyLong());
    }

    @Test
    @DisplayName("옵션 판매상태: 그 옵션만 변경 / 없는 옵션 404")
    void changeSkuStatus() {
        lockAs(15L, "CLR-0001");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0)));

        service.changeSkuStatus(ACTOR, 15L, 1L, new SkuStatusRequest(SkuStatus.STOPPED));
        expect(() -> service.changeSkuStatus(ACTOR, 15L, 2L, new SkuStatusRequest(SkuStatus.ON_SALE)), ErrorCode.PRODUCT_SKU_NOT_FOUND);

        verify(skuMapper).updateStatus(1L, SkuStatus.STOPPED, T, ACTOR);
        verify(skuMapper, times(1)).updateStatus(anyLong(), any(), any(), anyLong());
    }

    @Test
    @DisplayName("옵션 삭제: 옵션이 2개 이상이면 논리 삭제 / 마지막 옵션 409 PRODUCT_SKU_REQUIRED (시나리오 11) / 없는 옵션 404")
    void deleteSku() {
        lockAs(15L, "CLR-0001");
        lockAs(16L, "CLR-0002");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), skuRow(2L, "7N", 1)));
        given(skuMapper.findByProductIds(List.of(16L))).willReturn(List.of(skuRow(3L, null, 0)));

        service.deleteSku(ACTOR, 15L, 2L);
        expect(() -> service.deleteSku(ACTOR, 16L, 3L), ErrorCode.PRODUCT_SKU_REQUIRED);
        expect(() -> service.deleteSku(ACTOR, 15L, 3L), ErrorCode.PRODUCT_SKU_NOT_FOUND);

        verify(skuMapper).softDelete(2L, T, ACTOR);
        verify(skuMapper, times(1)).softDelete(anyLong(), any(), anyLong());
        // 재고 확인은 삭제할 옵션만, 삭제 전에 (마지막 옵션·없는 옵션은 확인까지 가지 않는다)
        InOrder order = inOrder(inventoryService, skuMapper);
        order.verify(inventoryService).ensureNoStock(List.of(2L));
        order.verify(skuMapper).softDelete(2L, T, ACTOR);
        verify(inventoryService, times(1)).ensureNoStock(any());
    }

    @Test
    @DisplayName("상품 삭제: 남은 옵션 모두의 재고를 확인한 뒤 논리 삭제 / 재고가 있으면 409 PRODUCT_HAS_STOCK, 옵션·상품 모두 그대로 (T05-01)")
    void deleteChecksStock() {
        lockAs(15L, "CLR-0001");
        lockAs(16L, "CLR-0002");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), skuRow(2L, "7N", 1)));
        given(skuMapper.findByProductIds(List.of(16L))).willReturn(List.of(skuRow(3L, null, 0)));
        willThrow(new BusinessException(ErrorCode.PRODUCT_HAS_STOCK)).given(inventoryService).ensureNoStock(List.of(3L));

        service.delete(ACTOR, 15L);
        expect(() -> service.delete(ACTOR, 16L), ErrorCode.PRODUCT_HAS_STOCK);

        InOrder order = inOrder(inventoryService, skuMapper, productMapper);
        order.verify(inventoryService).ensureNoStock(List.of(1L, 2L));
        order.verify(skuMapper).softDeleteByProduct(15L, T, ACTOR);
        order.verify(productMapper).softDelete(15L, T, ACTOR);
        verify(skuMapper, never()).softDeleteByProduct(eq(16L), any(), anyLong());
        verify(productMapper, never()).softDelete(eq(16L), any(), anyLong());
    }

    @Test
    @DisplayName("옵션 삭제: 재고가 남은 옵션이면 409 PRODUCT_HAS_STOCK, 삭제하지 않는다 (T05-01)")
    void deleteSkuWithStock() {
        lockAs(15L, "CLR-0001");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), skuRow(2L, "7N", 1)));
        willThrow(new BusinessException(ErrorCode.PRODUCT_HAS_STOCK)).given(inventoryService).ensureNoStock(List.of(1L));

        expect(() -> service.deleteSku(ACTOR, 15L, 1L), ErrorCode.PRODUCT_HAS_STOCK);
        verify(skuMapper, never()).softDelete(anyLong(), any(), anyLong());
    }

    // ===== 감사 로그 (T08-01b) =====

    @Test
    @DisplayName("감사 로그 — 상품 등록: CREATE · PRODUCT 한 줄, 대상 상품코드·상품명, 카테고리 코드, 옵션 목록(코드·옵션명·매입가·판매가)")
    void auditCreate() {
        given(categoryMapper.nextProductSeq(2L)).willReturn(1);

        service.create(ACTOR, request(null, sku(null, "6N"), sku(null, "7N")));

        Map<String, Object> map = recorded(AuditAction.CREATE, AuditTargetType.PRODUCT, 15L);
        assertThat(map).containsEntry("target", Map.of("productCode", "CLR-0001", "productName", "OO 염모제"))
                .containsEntry("categoryCode", "CLR");
        assertThat(map.get("skus")).isEqualTo(List.of(
                Map.of("skuCode", "CLR-0001-01", "optionName", "6N", "purchasePrice", new BigDecimal("6000"), "salePrice", new BigDecimal("9000")),
                Map.of("skuCode", "CLR-0001-02", "optionName", "7N", "purchasePrice", new BigDecimal("6000"), "salePrice", new BigDecimal("9000"))));
        verify(auditLogger, times(1)).record(anyLong(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("감사 로그 — 상품 수정: 바뀐 항목만(카테고리는 이름으로, 메모는 바뀜만) / 바뀐 것이 없으면 기록 안 함")
    void auditUpdate() {
        lockAs(15L, "CLR-0001");
        given(productMapper.findById(15L)).willReturn(Optional.of(productRow(15L, 2L)));
        given(categoryMapper.findById(4L)).willReturn(Optional.of(new ProductCategoryResponse(4L, "DRY", "드라이", 0, true, 0, T, T)));

        service.update(ACTOR, 15L, new ProductUpdateRequest(4L, " 새 이름 ", " ", null, ProductUnit.BOX, "비밀 메모"));

        Map<String, Object> map = recorded(AuditAction.UPDATE, AuditTargetType.PRODUCT, 15L);
        assertThat(map.get("target")).isEqualTo(Map.of("productCode", "CLR-0001", "productName", "상품"));
        assertThat(map.get("changes")).isEqualTo(Map.of(
                "categoryName", Map.of("before", "염모제", "after", "드라이"),
                "productName", Map.of("before", "상품", "after", "새 이름"),
                "unit", Map.of("before", ProductUnit.EA, "after", ProductUnit.BOX),
                "memo", Map.of("changed", true)));
        assertThat(map.toString()).doesNotContain("비밀 메모");

        clearInvocations(auditLogger);
        service.update(ACTOR, 15L, updateIn(2L));   // 지금 값과 같음
        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("감사 로그 — 상품 판매상태 일괄: 실제로 바뀐 옵션 수와 상태 전·후 / 이미 모두 그 상태면 기록 안 함")
    void auditChangeStatus() {
        lockAs(15L, "CLR-0001");
        given(productMapper.findById(15L)).willReturn(Optional.of(productRow(15L, 2L)));
        ProductSkuRow stopped = new ProductSkuRow(2L, 15L, "CODE-2", "7N", BigDecimal.ONE, BigDecimal.TEN, 0, SkuStatus.STOPPED, 1);
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), stopped));

        service.changeStatus(ACTOR, 15L, new SkuStatusRequest(SkuStatus.STOPPED));

        assertThat(recorded(AuditAction.UPDATE, AuditTargetType.PRODUCT, 15L)).isEqualTo(Map.of(
                "target", Map.of("productCode", "CLR-0001", "productName", "상품"),
                "changes", Map.of("status", Map.of("before", SkuStatus.ON_SALE, "after", SkuStatus.STOPPED)),
                "skuCount", 1));

        clearInvocations(auditLogger);
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(stopped));
        service.changeStatus(ACTOR, 15L, new SkuStatusRequest(SkuStatus.STOPPED));
        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("감사 로그 — 상품 삭제: DELETE · 상품코드·상품명·옵션 수, 삭제 뒤에 / 재고가 있어 409 면 기록 없음")
    void auditDelete() {
        lockAs(15L, "CLR-0001");
        given(productMapper.findById(15L)).willReturn(Optional.of(productRow(15L, 2L)));
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), skuRow(2L, "7N", 1)));

        service.delete(ACTOR, 15L);

        assertThat(recorded(AuditAction.DELETE, AuditTargetType.PRODUCT, 15L)).isEqualTo(Map.of(
                "target", Map.of("productCode", "CLR-0001", "productName", "상품"), "skuCount", 2));
        InOrder order = inOrder(productMapper, auditLogger);
        order.verify(productMapper).softDelete(15L, T, ACTOR);
        order.verify(auditLogger).record(anyLong(), any(), any(), any(), any());

        clearInvocations(auditLogger);
        lockAs(16L, "CLR-0002");
        given(skuMapper.findByProductIds(List.of(16L))).willReturn(List.of(skuRow(3L, null, 0)));
        willThrow(new BusinessException(ErrorCode.PRODUCT_HAS_STOCK)).given(inventoryService).ensureNoStock(List.of(3L));
        expect(() -> service.delete(ACTOR, 16L), ErrorCode.PRODUCT_HAS_STOCK);
        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("감사 로그 — 옵션 추가: CREATE · PRODUCT_SKU, 옵션 코드·상품코드·옵션명, 매입가·판매가·안전재고")
    void auditAddSku() {
        lockAs(15L, "CLR-0001");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0)));
        given(productMapper.nextSkuSeq(15L)).willReturn(2);
        willAnswer(inv -> {
            inv.<ProductSkuInsertParam>getArgument(0).setSkuId(77L);
            return 1;
        }).given(skuMapper).insert(any());

        service.addSku(ACTOR, 15L, new SkuCreateRequest(null, " 8N ", new BigDecimal("7000"), new BigDecimal("9500"), 2));

        assertThat(recorded(AuditAction.CREATE, AuditTargetType.PRODUCT_SKU, 77L)).isEqualTo(Map.of(
                "target", Map.of("skuCode", "CLR-0001-02", "productCode", "CLR-0001", "optionName", "8N"),
                "purchasePrice", new BigDecimal("7000"), "salePrice", new BigDecimal("9500"), "safetyStock", 2));
    }

    @Test
    @DisplayName("감사 로그 — 옵션 수정: 매입가·판매가 등 바뀐 항목만 전·후 / 금액은 compareTo(10 과 10.00 같음) — 바뀐 것이 없으면 기록 안 함")
    void auditUpdateSku() {
        lockAs(15L, "CLR-0001");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), skuRow(2L, "7N", 1)));

        service.updateSku(ACTOR, 15L, 2L, new SkuUpdateRequest("7N", new BigDecimal("6500"), new BigDecimal("9900"), 0, 1));

        assertThat(recorded(AuditAction.UPDATE, AuditTargetType.PRODUCT_SKU, 2L)).isEqualTo(Map.of(
                "target", Map.of("skuCode", "CODE-2", "productCode", "CLR-0001", "optionName", "7N"),
                "changes", Map.of("purchasePrice", Map.of("before", BigDecimal.ONE, "after", new BigDecimal("6500")),
                        "salePrice", Map.of("before", BigDecimal.TEN, "after", new BigDecimal("9900")))));

        clearInvocations(auditLogger);
        service.updateSku(ACTOR, 15L, 2L, new SkuUpdateRequest("7N", new BigDecimal("1.00"), new BigDecimal("10.00"), 0, 1));
        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("감사 로그 — 옵션 판매상태: 상태 전·후 (같은 상태면 기록 안 함) / 옵션 삭제: DELETE · 옵션 식별 정보 / 마지막 옵션 409 는 기록 없음")
    void auditSkuStatusAndDelete() {
        lockAs(15L, "CLR-0001");
        lockAs(16L, "CLR-0002");
        given(skuMapper.findByProductIds(List.of(15L))).willReturn(List.of(skuRow(1L, "6N", 0), skuRow(2L, "7N", 1)));
        given(skuMapper.findByProductIds(List.of(16L))).willReturn(List.of(skuRow(3L, null, 0)));

        service.changeSkuStatus(ACTOR, 15L, 1L, new SkuStatusRequest(SkuStatus.STOPPED));
        assertThat(recorded(AuditAction.UPDATE, AuditTargetType.PRODUCT_SKU, 1L).get("changes"))
                .isEqualTo(Map.of("status", Map.of("before", SkuStatus.ON_SALE, "after", SkuStatus.STOPPED)));

        clearInvocations(auditLogger);
        service.changeSkuStatus(ACTOR, 15L, 1L, new SkuStatusRequest(SkuStatus.ON_SALE)); // Mock 행은 여전히 판매중
        verifyNoInteractions(auditLogger);

        service.deleteSku(ACTOR, 15L, 2L);
        assertThat(recorded(AuditAction.DELETE, AuditTargetType.PRODUCT_SKU, 2L))
                .isEqualTo(Map.of("target", Map.of("skuCode", "CODE-2", "productCode", "CLR-0001", "optionName", "7N")));

        clearInvocations(auditLogger);
        expect(() -> service.deleteSku(ACTOR, 16L, 3L), ErrorCode.PRODUCT_SKU_REQUIRED);
        verifyNoInteractions(auditLogger);
    }

    private Map<String, Object> recorded(AuditAction action, AuditTargetType type, long targetId) {
        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(action), eq(type), eq(targetId), detail.capture());
        return detail.getValue().toMap();
    }

    // ===== 도우미 =====

    private void lockAs(long productId, String productCode) {
        given(productMapper.lockForUpdate(productId)).willReturn(Optional.of(productCode));
        given(queryService.detail(productId, true)).willReturn(mock(ProductResponse.class));
    }

    private static ProductRow productRow(long productId, long categoryId) {
        return new ProductRow(productId, "CLR-0001", categoryId, "CLR", "염모제", "상품", null, null, ProductUnit.EA, null, T, T);
    }

    private static ProductSkuRow skuRow(long skuId, String optionName, int sortOrder) {
        return new ProductSkuRow(skuId, 15L, "CODE-" + skuId, optionName, BigDecimal.ONE, BigDecimal.TEN, 0, SkuStatus.ON_SALE, sortOrder);
    }

    private static ProductUpdateRequest updateIn(long categoryId) {
        return new ProductUpdateRequest(categoryId, "상품", null, null, ProductUnit.EA, null);
    }

    private static SkuUpdateRequest skuUpdate(String optionName) {
        return new SkuUpdateRequest(optionName, BigDecimal.ONE, BigDecimal.TEN, 0, 0);
    }

    private ProductInsertParam capturedProduct() {
        ArgumentCaptor<ProductInsertParam> captor = ArgumentCaptor.forClass(ProductInsertParam.class);
        verify(productMapper).insert(captor.capture());
        return captor.getValue();
    }

    private List<ProductSkuInsertParam> capturedSkus(int count) {
        ArgumentCaptor<ProductSkuInsertParam> captor = ArgumentCaptor.forClass(ProductSkuInsertParam.class);
        verify(skuMapper, times(count)).insert(captor.capture());
        return captor.getAllValues();
    }

    private static void expect(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private static ProductCategoryResponse category(boolean active) {
        return new ProductCategoryResponse(2L, "CLR", "염모제", 20, active, 0, T, T);
    }

    private static ProductCreateRequest request(String productCode, SkuCreateRequest... skus) {
        return new ProductCreateRequest(productCode, 2L, "OO 염모제", "OO", "80g", ProductUnit.EA, null, Arrays.asList(skus));
    }

    private static ProductCreateRequest requestIn(long categoryId) {
        return new ProductCreateRequest(null, categoryId, "상품", null, null, ProductUnit.EA, null, List.of(sku(null, null)));
    }

    private static SkuCreateRequest sku(String code, String optionName) {
        return new SkuCreateRequest(code, optionName, new BigDecimal("6000"), new BigDecimal("9000"), 5);
    }

    private static DuplicateKeyException duplicate(String message) {
        return new DuplicateKeyException("insert failed", new SQLException(message, "23505"));
    }
}
