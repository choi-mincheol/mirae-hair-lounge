package com.hairlounge.mirae.domain.customer.service;

import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerCreateRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerResponse;
import com.hairlounge.mirae.domain.customer.dto.CustomerStatusRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerUpdateRequest;
import com.hairlounge.mirae.domain.customer.mapper.CustomerInsertParam;
import com.hairlounge.mirae.domain.customer.mapper.CustomerMapper;
import com.hairlounge.mirae.domain.customer.mapper.CustomerRow;
import com.hairlounge.mirae.domain.customer.mapper.CustomerValues;
import com.hairlounge.mirae.domain.receivable.service.ReceiptQueryService;
import com.hairlounge.mirae.domain.sales.service.SalesOrderQueryService;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;

/**
 * {@link CustomerCommandService} 단위 테스트. (T04-01 등록, T04-02 수정·상태 변경·삭제 — Mapper 는 Mock, 고정 시계,
 * 상세 조회는 실제 {@link CustomerQueryService})
 */
class CustomerCommandServiceTest {

    private static final long ACTOR = 3L;
    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 1, 0, 0, 0, ZoneOffset.UTC);
    private static final Instant NOW = Instant.parse("2026-12-03T05:00:00Z");
    private static final OffsetDateTime NOW_ODT = NOW.atOffset(ZoneOffset.UTC);

    private final CustomerMapper mapper = mock(CustomerMapper.class);
    /** 판매 이력 확인 (T06-02) — Mock 기본값 false = 판매 이력 없음 */
    private final SalesOrderQueryService salesOrderQueryService = mock(SalesOrderQueryService.class);
    /** 수금 기록 확인 (T09-01) — Mock 기본값 false = 수금 기록 없음 */
    private final ReceiptQueryService receiptQueryService = mock(ReceiptQueryService.class);
    /** 변경 감사 로그 (T08-01b) — 조회 서비스의 원문 조회 기록과는 다른 Mock */
    private final AuditLogger auditLogger = mock(AuditLogger.class);
    private final CustomerCommandService service = new CustomerCommandService(mapper, new CustomerQueryService(mapper, mock(AuditLogger.class)),
            salesOrderQueryService, receiptQueryService, auditLogger, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("등록: 코드 C-0001 채번, 공백 제거·빈 값 null, 전화·사업자번호는 숫자만 저장, 등록자 기록, 응답 휴대폰은 마스킹")
    void create() {
        given(mapper.nextCodeSeq()).willReturn(1L);
        given(mapper.existsByBusinessNo("1234567890", null)).willReturn(false);
        insertAssignsId(10L);
        given(mapper.findById(10L)).willReturn(Optional.of(row(10L, "C-0001", "01012345678")));

        CustomerResponse created = service.create(ACTOR, new CustomerCreateRequest("  헤어살롱 봄 ", " 김민희 ",
                "010-1234-5678", "031-123-4567", "123-45-67890", "16455", " 수원시 ", "", "  수원 ", "   "));

        ArgumentCaptor<CustomerInsertParam> param = ArgumentCaptor.forClass(CustomerInsertParam.class);
        verify(mapper).insert(param.capture());
        CustomerInsertParam p = param.getValue();
        assertThat(p.getCustomerCode()).isEqualTo("C-0001");
        assertThat(p.getSalonName()).isEqualTo("헤어살롱 봄");
        assertThat(p.getOwnerName()).isEqualTo("김민희");
        assertThat(p.getOwnerPhone()).isEqualTo("01012345678");
        assertThat(p.getSalonTel()).isEqualTo("0311234567");
        assertThat(p.getBusinessNo()).isEqualTo("1234567890");
        assertThat(p.getZipCode()).isEqualTo("16455");
        assertThat(p.getAddress()).isEqualTo("수원시");
        assertThat(p.getAddressDetail()).isNull();
        assertThat(p.getRegion()).isEqualTo("수원");
        assertThat(p.getMemo()).isNull();
        assertThat(p.getCreatedBy()).isEqualTo(ACTOR);
        assertThat(created.customerId()).isEqualTo(10L);
        assertThat(created.ownerPhone()).isEqualTo("010-****-5678");
        assertThat(created.ownerPhoneMasked()).isTrue();
    }

    @Test
    @DisplayName("등록: 상호만 입력 — 나머지는 모두 null, 사업자번호 중복 확인을 하지 않는다, 코드는 4자리 이상이면 그대로 (C-12345)")
    void createMinimal() {
        given(mapper.nextCodeSeq()).willReturn(12345L);
        insertAssignsId(11L);
        given(mapper.findById(11L)).willReturn(Optional.of(row(11L, "C-12345", null)));

        service.create(ACTOR, new CustomerCreateRequest("봄", null, "", null, "", null, null, null, null, null));

        ArgumentCaptor<CustomerInsertParam> param = ArgumentCaptor.forClass(CustomerInsertParam.class);
        verify(mapper).insert(param.capture());
        assertThat(param.getValue().getCustomerCode()).isEqualTo("C-12345");
        assertThat(param.getValue().getOwnerPhone()).isNull();
        assertThat(param.getValue().getBusinessNo()).isNull();
        verify(mapper, never()).existsByBusinessNo(anyString(), any());
    }

    @Test
    @DisplayName("등록: 삭제되지 않은 거래처가 쓰는 사업자번호 → 409 BUSINESS_NO_DUPLICATED, 채번·등록하지 않음 (시나리오 F-CUS-01)")
    void createDuplicateBusinessNo() {
        given(mapper.existsByBusinessNo("1234567890", null)).willReturn(true);

        assertThatThrownBy(() -> service.create(ACTOR, request("1234567890")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_NO_DUPLICATED);
        verify(mapper, never()).nextCodeSeq();
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("등록: 확인 뒤 동시 등록으로 사업자번호 유일 인덱스 위반 → 409 BUSINESS_NO_DUPLICATED (제약 이름으로 구분)")
    void createConcurrentDuplicateBusinessNo() {
        given(mapper.nextCodeSeq()).willReturn(2L);
        willThrow(duplicate("duplicate key value violates unique constraint \"uk_customer_business_no\""))
                .given(mapper).insert(any());

        assertThatThrownBy(() -> service.create(ACTOR, request("1234567890")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_NO_DUPLICATED);
    }

    @Test
    @DisplayName("등록: 그 밖의 유일 제약 위반(코드) → 409 DUPLICATE_RESOURCE")
    void createOtherDuplicate() {
        given(mapper.nextCodeSeq()).willReturn(3L);
        willThrow(duplicate("duplicate key value violates unique constraint \"uk_customer_code\"")).given(mapper).insert(any());

        assertThatThrownBy(() -> service.create(ACTOR, request(null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.DUPLICATE_RESOURCE);
    }

    @Test
    @DisplayName("요청·등록 파라미터의 toString 에 대표자명·휴대폰 원문이 없다 (ISMS L-4)")
    void toStringMasksPersonalInfo() {
        CustomerCreateRequest request = new CustomerCreateRequest("봄", "김민희", "010-1234-5678", null, null, null,
                "비밀 주소", null, null, "비밀 메모");
        CustomerInsertParam param = new CustomerInsertParam("C-0001", "봄", "김민희", "01012345678", null, null, null,
                null, null, null, null, 1L);

        assertThat(request.toString()).doesNotContain("김민희", "1234", "비밀").contains("김*희", "5678");
        assertThat(param.toString()).doesNotContain("김민희", "1234").contains("김*희", "010-****-5678");
    }

    // ===== 수정 (T04-02) =====

    @Test
    @DisplayName("수정: 같은 규칙으로 정리(공백·빈 값·숫자만), 사업자번호 중복은 자기 자신을 빼고 확인, 수정 시각·수정자 기록, 상세 반환")
    void update() {
        given(mapper.findById(10L)).willReturn(Optional.of(row(10L, "C-0001", "01012345678")));
        given(mapper.existsByBusinessNo("1234567890", 10L)).willReturn(false);
        given(mapper.update(eq(10L), any(), eq(NOW_ODT), eq(ACTOR))).willReturn(1);

        CustomerResponse updated = service.update(ACTOR, 10L, new CustomerUpdateRequest(" 새 이름 ", "", "010 9876 5432",
                null, "123-45-67890", null, null, null, " 화성 ", null));

        ArgumentCaptor<CustomerValues> values = ArgumentCaptor.forClass(CustomerValues.class);
        verify(mapper).update(eq(10L), values.capture(), eq(NOW_ODT), eq(ACTOR));
        assertThat(values.getValue()).isEqualTo(new CustomerValues("새 이름", null, "01098765432", null, "1234567890",
                null, null, null, "화성", null));
        assertThat(updated.customerId()).isEqualTo(10L);
        assertThat(values.getValue().toString()).doesNotContain("9876");
    }

    @Test
    @DisplayName("수정: 없거나 삭제된 거래처 → 404 CUSTOMER_NOT_FOUND, 중복 확인·수정하지 않음")
    void updateNotFound() {
        given(mapper.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(ACTOR, 99L, updateRequest("1234567890")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CUSTOMER_NOT_FOUND);
        verify(mapper, never()).existsByBusinessNo(anyString(), any());
        verify(mapper, never()).update(anyLong(), any(), any(), anyLong());
    }

    @Test
    @DisplayName("수정: 다른 거래처가 쓰는 사업자번호 → 409 BUSINESS_NO_DUPLICATED, 수정하지 않음")
    void updateDuplicateBusinessNo() {
        given(mapper.findById(10L)).willReturn(Optional.of(row(10L, "C-0001", null)));
        given(mapper.existsByBusinessNo("1234567890", 10L)).willReturn(true);

        assertThatThrownBy(() -> service.update(ACTOR, 10L, updateRequest("1234567890")))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_NO_DUPLICATED);
        verify(mapper, never()).update(anyLong(), any(), any(), anyLong());
    }

    @Test
    @DisplayName("수정: 확인 뒤 동시 요청으로 사업자번호 유일 인덱스 위반 → 409, 확인과 수정 사이에 삭제됨(0행) → 404")
    void updateRaces() {
        given(mapper.findById(10L)).willReturn(Optional.of(row(10L, "C-0001", null)));
        willThrow(duplicate("duplicate key value violates unique constraint \"uk_customer_business_no\""))
                .given(mapper).update(eq(10L), any(), any(), anyLong());
        assertThatThrownBy(() -> service.update(ACTOR, 10L, updateRequest("1234567890")))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_NO_DUPLICATED);

        given(mapper.findById(11L)).willReturn(Optional.of(row(11L, "C-0002", null)));
        given(mapper.update(eq(11L), any(), any(), anyLong())).willReturn(0);
        assertThatThrownBy(() -> service.update(ACTOR, 11L, updateRequest(null)))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CUSTOMER_NOT_FOUND);
    }

    // ===== 상태 변경 · 삭제 (T04-02) =====

    @Test
    @DisplayName("상태 변경: 비활성으로 바꾸고 수정 시각·수정자를 기록, 바뀐 상세 반환 / 없는 거래처 404")
    void changeStatus() {
        given(mapper.updateStatus(10L, CustomerStatus.INACTIVE, NOW_ODT, ACTOR)).willReturn(1);
        given(mapper.findById(10L)).willReturn(Optional.of(row(10L, "C-0001", null)));

        assertThat(service.changeStatus(ACTOR, 10L, new CustomerStatusRequest(CustomerStatus.INACTIVE)).customerId()).isEqualTo(10L);
        verify(mapper).updateStatus(10L, CustomerStatus.INACTIVE, NOW_ODT, ACTOR);

        given(mapper.updateStatus(eq(99L), any(), any(), anyLong())).willReturn(0);
        assertThatThrownBy(() -> service.changeStatus(ACTOR, 99L, new CustomerStatusRequest(CustomerStatus.ACTIVE)))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CUSTOMER_NOT_FOUND);
    }

    @Test
    @DisplayName("삭제: 논리 삭제(삭제 시각·삭제자) / 없거나 이미 삭제된 거래처 404 (먼저 조회 — 감사 로그 대상 정보, T08-01b), 확인 뒤 삭제됨(0행)도 404")
    void delete() {
        given(mapper.findById(10L)).willReturn(Optional.of(row(10L, "C-0001", null)));
        given(mapper.softDelete(10L, NOW_ODT, ACTOR)).willReturn(1);
        service.delete(ACTOR, 10L);
        verify(mapper).softDelete(10L, NOW_ODT, ACTOR);

        assertThatThrownBy(() -> service.delete(ACTOR, 99L))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CUSTOMER_NOT_FOUND);
        verify(mapper, never()).softDelete(eq(99L), any(), anyLong());

        given(mapper.findById(12L)).willReturn(Optional.of(row(12L, "C-0003", null)));
        given(mapper.softDelete(12L, NOW_ODT, ACTOR)).willReturn(0);
        assertThatThrownBy(() -> service.delete(ACTOR, 12L))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CUSTOMER_NOT_FOUND);
    }

    @Test
    @DisplayName("삭제: 판매 이력(상태 무관)이 있으면 409 CUSTOMER_HAS_ORDERS — 지우지 않고 비활성을 안내 (T06-02, F-CUS-04)")
    void deleteRejectedWhenCustomerHasOrders() {
        given(salesOrderQueryService.existsByCustomer(10L)).willReturn(true);

        assertThatThrownBy(() -> service.delete(ACTOR, 10L))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CUSTOMER_HAS_ORDERS);
                    assertThat(e.getMessage()).contains("비활성으로 바꿔 주세요");
                });
        verify(mapper, never()).softDelete(anyLong(), any(), anyLong());
    }

    @Test
    @DisplayName("삭제: 수금 기록(삭제되지 않은 것)이 있으면 409 CUSTOMER_HAS_RECEIPTS — 지우지 않고 감사 로그도 없음 (T09-01)")
    void deleteRejectedWhenCustomerHasReceipts() {
        given(mapper.findById(10L)).willReturn(Optional.of(row(10L, "C-0001", null)));
        given(receiptQueryService.existsByCustomer(10L)).willReturn(true);

        assertThatThrownBy(() -> service.delete(ACTOR, 10L))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CUSTOMER_HAS_RECEIPTS);
                    assertThat(e.getMessage()).contains("비활성으로 바꿔 주세요");
                });
        verify(mapper, never()).softDelete(anyLong(), any(), anyLong());
        verifyNoInteractions(auditLogger);
    }

    // ===== 감사 로그 (T08-01b) =====

    @Test
    @DisplayName("감사 로그 — 등록: CREATE · CUSTOMER, 대상 코드·상호, 사업자번호(하이픈)·지역 — 대표자명·휴대폰 원문 없음")
    void auditCreate() {
        given(mapper.nextCodeSeq()).willReturn(3L);
        insertAssignsId(30L);
        given(mapper.findById(30L)).willReturn(Optional.of(row(30L, "C-0003", "01012345678")));

        service.create(ACTOR, new CustomerCreateRequest(" 헤어살롱 봄 ", "김민희", "010-1234-5678", null, "123-45-67890",
                null, null, null, "수원", null));

        Map<String, Object> map = recorded(AuditAction.CREATE, 30L);
        assertThat(map).isEqualTo(Map.of("target", Map.of("customerCode", "C-0003", "salonName", "헤어살롱 봄"),
                "businessNo", "123-45-67890", "region", "수원"));
        assertThat(map.toString()).doesNotContain("김민희").doesNotContain("5678");
    }

    @Test
    @DisplayName("감사 로그 — 수정: 바뀐 항목만, 대표자명·휴대폰은 마스킹(원문 없음), 사업자번호는 하이픈 / 바뀐 것이 없으면 기록 안 함")
    void auditUpdate() {
        given(mapper.findById(10L)).willReturn(Optional.of(row(10L, "C-0001", "01012345678")));
        given(mapper.update(eq(10L), any(), eq(NOW_ODT), eq(ACTOR))).willReturn(1);

        service.update(ACTOR, 10L, new CustomerUpdateRequest(" 새 이름 ", "", "010 9876 5432",
                null, "123-45-67890", null, null, null, " 화성 ", "새 메모"));

        Map<String, Object> map = recorded(AuditAction.UPDATE, 10L);
        assertThat(map.get("target")).isEqualTo(Map.of("customerCode", "C-0001", "salonName", "헤어살롱 봄"));
        Map<String, Object> ownerName = new java.util.HashMap<>();
        ownerName.put("before", "김*희");
        ownerName.put("after", null);
        Map<String, Object> businessNo = new java.util.HashMap<>();
        businessNo.put("before", null);
        businessNo.put("after", "123-45-67890");
        assertThat(map.get("changes")).isEqualTo(Map.of(
                "salonName", Map.of("before", "헤어살롱 봄", "after", "새 이름"),
                "ownerName", ownerName,
                "ownerPhone", Map.of("before", "010-****-5678", "after", "010-****-5432"),
                "businessNo", businessNo,
                "region", Map.of("before", "수원", "after", "화성"),
                "memo", Map.of("changed", true)));
        assertThat(map.toString()).doesNotContain("김민희").doesNotContain("1234-5678").doesNotContain("9876").doesNotContain("새 메모");

        clearInvocations(auditLogger);
        service.update(ACTOR, 10L, new CustomerUpdateRequest("헤어살롱 봄", "김민희", "01012345678", null, null,
                null, null, null, "수원", null));
        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("감사 로그 — 상태 변경: 상태 전·후 (같은 상태면 기록 안 함) / 삭제: DELETE · 코드·상호 / 판매 이력 409·없음 404 는 기록 없음")
    void auditStatusAndDelete() {
        given(mapper.findById(10L)).willReturn(Optional.of(row(10L, "C-0001", null)));
        given(mapper.updateStatus(eq(10L), any(), eq(NOW_ODT), eq(ACTOR))).willReturn(1);
        given(mapper.softDelete(10L, NOW_ODT, ACTOR)).willReturn(1);

        service.changeStatus(ACTOR, 10L, new CustomerStatusRequest(CustomerStatus.INACTIVE));
        assertThat(recorded(AuditAction.UPDATE, 10L)).isEqualTo(Map.of(
                "target", Map.of("customerCode", "C-0001", "salonName", "헤어살롱 봄"),
                "changes", Map.of("status", Map.of("before", CustomerStatus.ACTIVE, "after", CustomerStatus.INACTIVE))));

        clearInvocations(auditLogger);
        service.changeStatus(ACTOR, 10L, new CustomerStatusRequest(CustomerStatus.ACTIVE));   // 이미 ACTIVE
        verifyNoInteractions(auditLogger);

        service.delete(ACTOR, 10L);
        assertThat(recorded(AuditAction.DELETE, 10L))
                .isEqualTo(Map.of("target", Map.of("customerCode", "C-0001", "salonName", "헤어살롱 봄")));

        clearInvocations(auditLogger);
        given(salesOrderQueryService.existsByCustomer(11L)).willReturn(true);
        assertThatThrownBy(() -> service.delete(ACTOR, 11L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.delete(ACTOR, 99L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.changeStatus(ACTOR, 99L, new CustomerStatusRequest(CustomerStatus.INACTIVE)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(auditLogger);
    }

    private Map<String, Object> recorded(AuditAction action, long customerId) {
        ArgumentCaptor<AuditChanges> detail = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(action), eq(AuditTargetType.CUSTOMER), eq(customerId), detail.capture());
        return detail.getValue().toMap();
    }

    // ===== 도우미 =====

    private static CustomerUpdateRequest updateRequest(String businessNo) {
        return new CustomerUpdateRequest("봄", null, null, null, businessNo, null, null, null, null, null);
    }


    /** MyBatis 가 생성된 ID 를 채우는 동작을 흉내 낸다 (Mock 은 채우지 않음 → S-031) */
    private void insertAssignsId(long id) {
        willAnswer(inv -> {
            inv.<CustomerInsertParam>getArgument(0).setCustomerId(id);
            return 1;
        }).given(mapper).insert(any());
    }

    private static CustomerCreateRequest request(String businessNo) {
        return new CustomerCreateRequest("봄", null, null, null, businessNo, null, null, null, null, null);
    }

    private static CustomerRow row(long id, String code, String phone) {
        return new CustomerRow(id, code, "헤어살롱 봄", "김민희", phone, null, null, null, null, null, "수원",
                CustomerStatus.ACTIVE, null, T, T);
    }

    /** PostgreSQL 이 주는 것과 같은 모양의 유일 제약 위반 예외 (원인 메시지에 제약 이름) */
    private static DuplicateKeyException duplicate(String message) {
        return new DuplicateKeyException("insert failed", new SQLException(message, "23505"));
    }
}
