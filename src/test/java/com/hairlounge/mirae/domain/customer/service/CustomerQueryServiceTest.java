package com.hairlounge.mirae.domain.customer.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerSortColumn;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerResponse;
import com.hairlounge.mirae.domain.customer.dto.CustomerSummaryResponse;
import com.hairlounge.mirae.domain.customer.dto.CustomerStatementInfo;
import com.hairlounge.mirae.domain.customer.mapper.CustomerMapper;
import com.hairlounge.mirae.domain.customer.mapper.CustomerRow;
import com.hairlounge.mirae.domain.customer.mapper.CustomerSearchCondition;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * {@link CustomerQueryService} 단위 테스트 — 검색 조건 정리, 마스킹, 원문 조회. (T04-01, Mapper 는 Mock)
 */
class CustomerQueryServiceTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 1, 0, 0, 0, ZoneOffset.UTC);

    private final CustomerMapper mapper = mock(CustomerMapper.class);
    private final CustomerQueryService service = new CustomerQueryService(mapper);

    @Test
    @DisplayName("목록: 검색어 이스케이프·지역 공백 제거·정렬 해석 후 조회, 대표자명·휴대폰은 마스킹, 매장 전화는 하이픈만 (시나리오 3)")
    void searchMasks() {
        CustomerSearchCondition cond = new CustomerSearchCondition("100\\%", "수원", CustomerStatus.ACTIVE);
        Sort<CustomerSortColumn> sort = new Sort<>(CustomerSortColumn.SALON_NAME, SortDirection.DESC);
        given(mapper.count(cond)).willReturn(21L);
        given(mapper.search(cond, sort, 10, 20)).willReturn(List.of(row(1L, "김민희", "01012345678", "0311234567")));

        PageResponse<CustomerSummaryResponse> page = service.search(" 100% ", "  수원 ", CustomerStatus.ACTIVE,
                new PageRequest(2, 10), "salonName,desc");

        CustomerSummaryResponse first = page.content().getFirst();
        assertThat(first.ownerName()).isEqualTo("김*희");
        assertThat(first.ownerPhone()).isEqualTo("010-****-5678");
        assertThat(first.salonTel()).isEqualTo("031-123-4567");
        assertThat(page.totalElements()).isEqualTo(21L);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    @DisplayName("목록: 0건이면 목록 조회를 하지 않는다, 지역이 공백뿐이면 조건 없음, 정렬 기본값은 코드 오름차순")
    void searchEmpty() {
        CustomerSearchCondition cond = new CustomerSearchCondition(null, null, null);
        given(mapper.count(cond)).willReturn(0L);

        PageResponse<CustomerSummaryResponse> page = service.search(null, "  ", null, new PageRequest(0, 20), null);

        assertThat(page.content()).isEmpty();
        verify(mapper, never()).search(any(), any(), anyInt(), anyLong());
        assertThat(CustomerQueryService.DEFAULT_SORT.column()).isEqualTo(CustomerSortColumn.CUSTOMER_CODE);
    }

    @Test
    @DisplayName("목록: 허용하지 않는 정렬 → 400 INVALID_INPUT")
    void searchInvalidSort() {
        assertThatThrownBy(() -> service.search(null, null, null, new PageRequest(0, 20), "ownerPhone,asc"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("상세: 휴대폰은 마스킹(ownerPhoneMasked=true), 대표자명은 원문, 매장 전화·사업자번호는 하이픈 표시")
    void detailMasked() {
        given(mapper.findById(5L)).willReturn(Optional.of(row(5L, "김민희", "01012345678", "021234567")));

        CustomerResponse detail = service.detail(1L, 5L, false);

        assertThat(detail.ownerName()).isEqualTo("김민희");
        assertThat(detail.ownerPhone()).isEqualTo("010-****-5678");
        assertThat(detail.ownerPhoneMasked()).isTrue();
        assertThat(detail.salonTel()).isEqualTo("02-123-4567");
        assertThat(detail.businessNo()).isEqualTo("123-45-67890");
        assertThat(detail.toString()).doesNotContain("김민희", "1234");
    }

    @Test
    @DisplayName("상세 원문 조회: 휴대폰 원문(하이픈 표시), ownerPhoneMasked=false. 응답의 toString 에는 원문이 없다")
    void detailUnmasked() {
        given(mapper.findById(5L)).willReturn(Optional.of(row(5L, "김민희", "01012345678", null)));

        CustomerResponse detail = service.detail(1L, 5L, true);

        assertThat(detail.ownerPhone()).isEqualTo("010-1234-5678");
        assertThat(detail.ownerPhoneMasked()).isFalse();
        assertThat(detail.toString()).doesNotContain("010-1234-5678", "김민희");
    }

    @Test
    @DisplayName("상세: 휴대폰이 없으면 마스킹 표시도 false (화면에 [보기] 버튼 없음)")
    void detailWithoutPhone() {
        given(mapper.findById(5L)).willReturn(Optional.of(row(5L, null, null, null)));

        CustomerResponse detail = service.detail(1L, 5L, false);

        assertThat(detail.ownerPhone()).isNull();
        assertThat(detail.ownerPhoneMasked()).isFalse();
    }

    @Test
    @DisplayName("상세: 없거나 삭제된 거래처 → 404 CUSTOMER_NOT_FOUND")
    void detailNotFound() {
        given(mapper.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(1L, 99L, true))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CUSTOMER_NOT_FOUND);
    }

    @Test
    @DisplayName("명세서용(T06-05): 상호·사업자번호(하이픈)·대표자명 원문·주소(기본+상세)·매장 전화(하이픈) — 대표자 휴대폰은 담지 않고, toString 은 대표자명 마스킹")
    void findForStatement() {
        CustomerRow r = new CustomerRow(5L, "C-0005", "헤어살롱 봄", "김민희", "01012345678", "0311234567", "1234567890", "16455",
                "수원시 팔달구 1", " 2층 ", "수원", CustomerStatus.ACTIVE, null, T, T);
        given(mapper.findById(5L)).willReturn(Optional.of(r));

        CustomerStatementInfo info = service.findForStatement(1L, 5L, "SO-20261208-0001").orElseThrow();

        assertThat(info.customerCode()).isEqualTo("C-0005");
        assertThat(info.salonName()).isEqualTo("헤어살롱 봄");
        assertThat(info.businessNo()).isEqualTo("123-45-67890");
        assertThat(info.ownerName()).isEqualTo("김민희");
        assertThat(info.address()).isEqualTo("수원시 팔달구 1 2층");
        assertThat(info.salonTel()).isEqualTo("031-123-4567");
        assertThat(info.toString()).doesNotContain("김민희").doesNotContain("01012345678");
    }

    @Test
    @DisplayName("명세서용: 주소·사업자번호·전화가 없으면 null, 없거나 삭제된 거래처면 빈 결과(404 아님 — 명세서는 판매의 상호로 인쇄)")
    void findForStatementEmptyValuesAndMissing() {
        given(mapper.findById(6L)).willReturn(Optional.of(new CustomerRow(6L, "C-0006", "살롱", "이수", null, null, null, null,
                null, null, null, CustomerStatus.ACTIVE, null, T, T)));
        given(mapper.findById(99L)).willReturn(Optional.empty());

        CustomerStatementInfo info = service.findForStatement(1L, 6L, "SO-1").orElseThrow();
        assertThat(info.businessNo()).isNull();
        assertThat(info.address()).isNull();
        assertThat(info.salonTel()).isNull();
        assertThat(service.findForStatement(1L, 99L, "SO-1")).isEmpty();
    }

    private static CustomerRow row(long id, String ownerName, String ownerPhone, String salonTel) {
        return new CustomerRow(id, "C-0001", "헤어살롱 봄", ownerName, ownerPhone, salonTel, "1234567890", "16455",
                "수원시", null, "수원", CustomerStatus.ACTIVE, null, T, T);
    }
}
