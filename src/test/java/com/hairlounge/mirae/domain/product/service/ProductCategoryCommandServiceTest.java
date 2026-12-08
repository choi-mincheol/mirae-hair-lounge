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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link ProductCategoryCommandService} 단위 테스트. (T03-01 — Mapper 는 Mock, 고정 시계)
 */
class ProductCategoryCommandServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T01:00:00Z");
    private static final OffsetDateTime NOW_ODT = NOW.atOffset(ZoneOffset.UTC);
    private static final long ACTOR = 1L;

    private final ProductCategoryMapper mapper = mock(ProductCategoryMapper.class);
    private final AuditLogger auditLogger = mock(AuditLogger.class);
    private final ProductCategoryCommandService service =
            new ProductCategoryCommandService(mapper, auditLogger, Clock.fixed(NOW, ZoneOffset.UTC));

    // ===== 등록 =====

    @Test
    @DisplayName("등록: 이름 앞뒤 공백 제거, 등록자 기록, 등록된 카테고리 상세를 돌려준다")
    void create() {
        given(mapper.existsByCode("TRT")).willReturn(false);
        given(mapper.existsByName("트리트먼트", null)).willReturn(false);
        // MyBatis 가 생성된 ID 를 채우는 동작을 흉내 낸다 (Mock 은 채우지 않음 → S-031)
        willAnswer(inv -> {
            inv.<ProductCategoryInsertParam>getArgument(0).setCategoryId(9L);
            return 1;
        }).given(mapper).insert(any());
        given(mapper.findById(9L)).willReturn(Optional.of(response(9L, "TRT", "트리트먼트")));

        ProductCategoryResponse created = service.create(ACTOR, new ProductCategoryCreateRequest("TRT", "  트리트먼트 ", 80));

        ArgumentCaptor<ProductCategoryInsertParam> param = ArgumentCaptor.forClass(ProductCategoryInsertParam.class);
        verify(mapper).insert(param.capture());
        assertThat(param.getValue().getCategoryCode()).isEqualTo("TRT");
        assertThat(param.getValue().getCategoryName()).isEqualTo("트리트먼트");
        assertThat(param.getValue().getSortOrder()).isEqualTo(80);
        assertThat(param.getValue().getCreatedBy()).isEqualTo(ACTOR);
        assertThat(created.categoryId()).isEqualTo(9L);
    }

    @Test
    @DisplayName("등록: 코드 중복 → 409 CATEGORY_CODE_DUPLICATED, 등록하지 않음")
    void createDuplicateCode() {
        given(mapper.existsByCode("PRM")).willReturn(true);

        assertThatThrownBy(() -> service.create(ACTOR, new ProductCategoryCreateRequest("PRM", "새이름", 1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_CODE_DUPLICATED);
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("등록: 이름 중복(공백 제거 후 비교) → 409 CATEGORY_NAME_DUPLICATED, 등록하지 않음")
    void createDuplicateName() {
        given(mapper.existsByCode("NEW")).willReturn(false);
        given(mapper.existsByName("파마약", null)).willReturn(true);

        assertThatThrownBy(() -> service.create(ACTOR, new ProductCategoryCreateRequest("NEW", " 파마약 ", 1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_NAME_DUPLICATED);
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("등록: 사전 확인 뒤 동시 등록으로 코드 유일 제약 위반 → 공통 409 가 아니라 CATEGORY_CODE_DUPLICATED")
    void createRaceOnCode() {
        willThrow(duplicate("duplicate key value violates unique constraint \"uk_product_category_code\""))
                .given(mapper).insert(any());

        assertThatThrownBy(() -> service.create(ACTOR, new ProductCategoryCreateRequest("TRT", "트리트먼트", 1)))
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_CODE_DUPLICATED);
    }

    @Test
    @DisplayName("등록: 동시 등록으로 이름 유일 제약 위반 → CATEGORY_NAME_DUPLICATED")
    void createRaceOnName() {
        willThrow(duplicate("duplicate key value violates unique constraint \"uk_product_category_name\""))
                .given(mapper).insert(any());

        assertThatThrownBy(() -> service.create(ACTOR, new ProductCategoryCreateRequest("TRT", "트리트먼트", 1)))
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_NAME_DUPLICATED);
    }

    // ===== 수정 =====

    @Test
    @DisplayName("수정: 이름(공백 제거)·정렬·사용 여부·수정 시각·수정자를 넘기고, 자기 자신은 이름 중복 확인에서 뺀다")
    void update() {
        given(mapper.findById(3L)).willReturn(Optional.of(response(3L, "CLR", "염모제")));
        given(mapper.existsByName("염모제·탈색제", 3L)).willReturn(false);

        service.update(ACTOR, 3L, new ProductCategoryUpdateRequest(" 염모제·탈색제 ", 25, false));

        verify(mapper).update(3L, "염모제·탈색제", 25, false, NOW_ODT, ACTOR);
    }

    @Test
    @DisplayName("수정: 없는 카테고리 → 404 CATEGORY_NOT_FOUND, 수정하지 않음")
    void updateMissing() {
        given(mapper.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(ACTOR, 99L, new ProductCategoryUpdateRequest("이름", 1, true)))
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_NOT_FOUND);
        verify(mapper, never()).update(anyLong(), anyString(), anyInt(), anyBoolean(), any(), anyLong());
    }

    @Test
    @DisplayName("수정: 다른 카테고리와 이름 중복 → 409 CATEGORY_NAME_DUPLICATED, 수정하지 않음")
    void updateDuplicateName() {
        given(mapper.findById(3L)).willReturn(Optional.of(response(3L, "CLR", "염모제")));
        given(mapper.existsByName("파마약", 3L)).willReturn(true);

        assertThatThrownBy(() -> service.update(ACTOR, 3L, new ProductCategoryUpdateRequest("파마약", 1, true)))
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_NAME_DUPLICATED);
        verify(mapper, never()).update(anyLong(), anyString(), anyInt(), anyBoolean(), any(), anyLong());
    }

    @Test
    @DisplayName("수정: 동시 수정으로 이름 유일 제약 위반 → CATEGORY_NAME_DUPLICATED")
    void updateRace() {
        given(mapper.findById(3L)).willReturn(Optional.of(response(3L, "CLR", "염모제")));
        willThrow(duplicate("uk_product_category_name")).given(mapper)
                .update(eq(3L), anyString(), anyInt(), anyBoolean(), any(), anyLong());

        assertThatThrownBy(() -> service.update(ACTOR, 3L, new ProductCategoryUpdateRequest("새이름", 1, true)))
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_NAME_DUPLICATED);
    }

    // ===== 삭제 =====

    @Test
    @DisplayName("삭제: 연결된 상품이 없으면 삭제한다")
    void delete() {
        given(mapper.findById(5L)).willReturn(Optional.of(response(5L, "TRT", "트리트먼트")));
        given(mapper.countAllProducts(5L)).willReturn(0L);

        service.delete(ACTOR, 5L);

        verify(mapper).delete(5L);
    }

    @Test
    @DisplayName("삭제: 상품이 연결돼 있으면(삭제된 상품 포함) 409 CATEGORY_IN_USE, 삭제하지 않음")
    void deleteInUse() {
        given(mapper.findById(1L)).willReturn(Optional.of(response(1L, "PRM", "파마약")));
        given(mapper.countAllProducts(1L)).willReturn(1L);

        assertThatThrownBy(() -> service.delete(ACTOR, 1L))
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_IN_USE);
        verify(mapper, never()).delete(anyLong());
    }

    @Test
    @DisplayName("삭제: 확인 뒤 상품이 등록돼 FK 위반 → CATEGORY_IN_USE")
    void deleteRace() {
        given(mapper.findById(5L)).willReturn(Optional.of(response(5L, "TRT", "트리트먼트")));
        given(mapper.countAllProducts(5L)).willReturn(0L);
        willThrow(new DataIntegrityViolationException("fk_product_category")).given(mapper).delete(5L);

        assertThatThrownBy(() -> service.delete(ACTOR, 5L))
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_IN_USE);
    }

    @Test
    @DisplayName("삭제: 없는 카테고리 → 404 CATEGORY_NOT_FOUND")
    void deleteMissing() {
        given(mapper.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(ACTOR, 99L))
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_NOT_FOUND);
        verify(mapper, never()).countAllProducts(anyLong());
        verify(mapper, never()).delete(anyLong());
    }

    @Test
    @DisplayName("등록 전 이름 중복 확인은 등록일 때 제외 ID 없이(null) 호출한다")
    void createChecksNameWithoutExclusion() {
        given(mapper.existsByCode("ABC")).willReturn(false);
        given(mapper.existsByName(anyString(), isNull())).willReturn(true);

        assertThatThrownBy(() -> service.create(ACTOR, new ProductCategoryCreateRequest("ABC", "이름", 1)))
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_NAME_DUPLICATED);
    }

    // ===== 감사 로그 (T08-01b) =====

    @Test
    @DisplayName("감사 로그 — 등록: CREATE · PRODUCT_CATEGORY, 대상 코드·이름, 정렬 순서")
    void auditCreate() {
        given(mapper.existsByCode("ABC")).willReturn(false);
        given(mapper.existsByName("새분류", null)).willReturn(false);
        willAnswer(inv -> {
            inv.<ProductCategoryInsertParam>getArgument(0).setCategoryId(30L);
            return 1;
        }).given(mapper).insert(any());
        given(mapper.findById(30L)).willReturn(Optional.of(response(30L, "ABC", "새분류")));

        service.create(ACTOR, new ProductCategoryCreateRequest("ABC", " 새분류 ", 70));

        assertThat(recorded(AuditAction.CREATE, 30L)).isEqualTo(Map.of(
                "target", Map.of("categoryCode", "ABC", "categoryName", "새분류"), "sortOrder", 70));
    }

    @Test
    @DisplayName("감사 로그 — 수정: 바뀐 항목(이름·사용 여부)만 전·후, 그대로인 정렬 순서는 없음")
    void auditUpdateOnlyChanges() {
        given(mapper.findById(3L)).willReturn(Optional.of(response(3L, "CLR", "염모제")));

        service.update(ACTOR, 3L, new ProductCategoryUpdateRequest(" 염모제·탈색제 ", 10, false));

        assertThat(recorded(AuditAction.UPDATE, 3L)).isEqualTo(Map.of(
                "target", Map.of("categoryCode", "CLR", "categoryName", "염모제"),
                "changes", Map.of("categoryName", Map.of("before", "염모제", "after", "염모제·탈색제"),
                        "active", Map.of("before", true, "after", false))));
    }

    @Test
    @DisplayName("감사 로그 — 수정했지만 바뀐 것이 없으면 기록하지 않는다")
    void auditUpdateNoChanges() {
        given(mapper.findById(3L)).willReturn(Optional.of(response(3L, "CLR", "염모제")));

        service.update(ACTOR, 3L, new ProductCategoryUpdateRequest("염모제", 10, true));

        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("감사 로그 — 삭제: DELETE · 코드·이름(행이 사라져도 알아보게) / 사용 중 409·없음 404 는 기록 없음")
    void auditDelete() {
        given(mapper.findById(5L)).willReturn(Optional.of(response(5L, "TRT", "트리트먼트")));
        given(mapper.countAllProducts(5L)).willReturn(0L);
        service.delete(ACTOR, 5L);
        assertThat(recorded(AuditAction.DELETE, 5L)).isEqualTo(Map.of(
                "target", Map.of("categoryCode", "TRT", "categoryName", "트리트먼트")));

        org.mockito.Mockito.clearInvocations(auditLogger);
        given(mapper.findById(1L)).willReturn(Optional.of(response(1L, "PRM", "파마약")));
        given(mapper.countAllProducts(1L)).willReturn(1L);
        assertThatThrownBy(() -> service.delete(ACTOR, 1L)).extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_IN_USE);
        given(mapper.findById(99L)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(ACTOR, 99L)).extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_NOT_FOUND);
        verifyNoInteractions(auditLogger);
    }

    private Map<String, Object> recorded(AuditAction action, long categoryId) {
        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(action), eq(AuditTargetType.PRODUCT_CATEGORY), eq(categoryId), detail.capture());
        return detail.getValue().toMap();
    }

    private static ProductCategoryResponse response(long id, String code, String name) {
        return new ProductCategoryResponse(id, code, name, 10, true, 0, NOW_ODT, NOW_ODT);
    }

    /** PostgreSQL 이 주는 것과 같은 모양의 유일 제약 위반 예외 (원인 메시지에 제약 이름) */
    private static DuplicateKeyException duplicate(String message) {
        return new DuplicateKeyException("insert failed", new SQLException(message, "23505"));
    }
}
