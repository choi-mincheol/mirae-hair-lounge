package com.hairlounge.mirae.domain.customer.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerCreateRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerResponse;
import com.hairlounge.mirae.domain.customer.mapper.CustomerInsertParam;
import com.hairlounge.mirae.domain.customer.mapper.CustomerMapper;
import com.hairlounge.mirae.domain.customer.mapper.CustomerRow;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * {@link CustomerCommandService} 단위 테스트. (T04-01 — Mapper 는 Mock, 상세 조회는 실제 {@link CustomerQueryService})
 */
class CustomerCommandServiceTest {

    private static final long ACTOR = 3L;
    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 1, 0, 0, 0, ZoneOffset.UTC);

    private final CustomerMapper mapper = mock(CustomerMapper.class);
    private final CustomerCommandService service = new CustomerCommandService(mapper, new CustomerQueryService(mapper));

    @Test
    @DisplayName("등록: 코드 C-0001 채번, 공백 제거·빈 값 null, 전화·사업자번호는 숫자만 저장, 등록자 기록, 응답 휴대폰은 마스킹")
    void create() {
        given(mapper.nextCodeSeq()).willReturn(1L);
        given(mapper.existsByBusinessNo("1234567890")).willReturn(false);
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
        verify(mapper, never()).existsByBusinessNo(anyString());
    }

    @Test
    @DisplayName("등록: 삭제되지 않은 거래처가 쓰는 사업자번호 → 409 BUSINESS_NO_DUPLICATED, 채번·등록하지 않음 (시나리오 F-CUS-01)")
    void createDuplicateBusinessNo() {
        given(mapper.existsByBusinessNo("1234567890")).willReturn(true);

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

    // ===== 도우미 =====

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
