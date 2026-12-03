package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;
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
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * {@link ProductCommandService} 단위 테스트 — 상품 등록 (T03-02, Mapper·조회 서비스는 Mock).
 */
class ProductCommandServiceTest {

    private static final long ACTOR = 1L;
    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.UTC);

    private final ProductMapper productMapper = mock(ProductMapper.class);
    private final ProductSkuMapper skuMapper = mock(ProductSkuMapper.class);
    private final ProductCategoryMapper categoryMapper = mock(ProductCategoryMapper.class);
    private final ProductQueryService queryService = mock(ProductQueryService.class);
    private final ProductCommandService service = new ProductCommandService(productMapper, skuMapper, categoryMapper, queryService);

    @BeforeEach
    void defaults() {
        given(categoryMapper.findById(2L)).willReturn(Optional.of(category(true)));
        // MyBatis 가 생성된 ID 를 채우는 동작을 흉내 낸다 (Mock 은 채우지 않음 → S-031)
        willAnswer(inv -> {
            inv.<ProductInsertParam>getArgument(0).setProductId(15L);
            return 1;
        }).given(productMapper).insert(any());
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

    // ===== 도우미 =====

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
