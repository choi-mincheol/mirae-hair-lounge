package com.hairlounge.mirae.domain.customer.mapper;

import com.hairlounge.mirae.domain.customer.domain.CustomerSortColumn;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link CustomerMapper} 테스트 — 실제 PostgreSQL. (T04-01 등록·채번·검색·정렬·상세, T04-02 수정·상태·논리 삭제)
 *
 * <p>DB 는 테스트 클래스 간 공유된다 — 테스트마다 고유 지역명(region)을 붙여 그 지역으로만 조회한다 (S-033). 각 테스트는 롤백된다.</p>
 */
@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@UseEmbeddedPostgres
class CustomerMapperTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.UTC);
    private static final Sort<CustomerSortColumn> BY_CODE = new Sort<>(CustomerSortColumn.CUSTOMER_CODE, SortDirection.ASC);

    @Autowired
    private CustomerMapper customerMapper;
    @Autowired
    private JdbcTemplate jdbc;

    /** 이 테스트만의 지역명 — 다른 테스트가 커밋한 거래처와 섞이지 않게 */
    private String region;

    @BeforeEach
    void uniqueRegion() {
        region = "지역" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    @DisplayName("코드 채번: 같은 트랜잭션에서 여러 번 불러도 매번 다음 번호를 준다 (MyBatis 1차 캐시에 막히지 않음 — S-043)")
    void nextCodeSeq() {
        long first = customerMapper.nextCodeSeq();
        long second = customerMapper.nextCodeSeq();
        long third = customerMapper.nextCodeSeq();

        assertThat(second).isEqualTo(first + 1);
        assertThat(third).isEqualTo(second + 1);
    }

    @Test
    @DisplayName("등록 → 상세: 모든 칼럼이 저장되고(숫자만 저장된 번호 그대로), 상태는 ACTIVE, 생성 ID 가 파라미터에 채워진다")
    void insertAndFind() {
        CustomerInsertParam param = new CustomerInsertParam(CustomerSchemaTest.randomCode(), "헤어살롱 봄", "김민희",
                "01012345678", "0311234567", CustomerSchemaTest.randomBusinessNo(), "16455", "경기 수원시 팔달구 1",
                "2층", region, "오전 배송 선호", 7L);
        customerMapper.insert(param);

        CustomerRow row = customerMapper.findById(param.getCustomerId()).orElseThrow();

        assertThat(row.customerCode()).isEqualTo(param.getCustomerCode());
        assertThat(row.salonName()).isEqualTo("헤어살롱 봄");
        assertThat(row.ownerName()).isEqualTo("김민희");
        assertThat(row.ownerPhone()).isEqualTo("01012345678");
        assertThat(row.salonTel()).isEqualTo("0311234567");
        assertThat(row.businessNo()).isEqualTo(param.getBusinessNo());
        assertThat(row.zipCode()).isEqualTo("16455");
        assertThat(row.address()).isEqualTo("경기 수원시 팔달구 1");
        assertThat(row.addressDetail()).isEqualTo("2층");
        assertThat(row.region()).isEqualTo(region);
        assertThat(row.status()).isEqualTo(CustomerStatus.ACTIVE);
        assertThat(row.memo()).isEqualTo("오전 배송 선호");
        assertThat(row.createdAt()).isNotNull();
        assertThat(jdbc.queryForObject("SELECT created_by FROM customer WHERE customer_id = ?", Long.class,
                param.getCustomerId())).isEqualTo(7L);
    }

    @Test
    @DisplayName("조회 행의 toString 에는 대표자명·휴대폰 원문이 없다 (ISMS L-4)")
    void rowToStringMasksPersonalInfo() {
        long id = customer("마스킹 미용실", "김민희", "01012345678");

        String text = customerMapper.findById(id).orElseThrow().toString();

        assertThat(text).doesNotContain("김민희", "01012345678", "1234").contains("김*희", "010-****-5678");
    }

    @Test
    @DisplayName("사업자번호 사용 여부: 삭제되지 않은 거래처만 본다, 동시 등록 충돌은 DuplicateKeyException")
    void existsByBusinessNo() {
        String businessNo = CustomerSchemaTest.randomBusinessNo();
        assertThat(customerMapper.existsByBusinessNo(businessNo, null)).isFalse();

        insertWithBusinessNo(businessNo);
        assertThat(customerMapper.existsByBusinessNo(businessNo, null)).isTrue();
        assertThatThrownBy(() -> insertWithBusinessNo(businessNo))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_customer_business_no");
    }

    @Test
    @DisplayName("삭제된 사업자번호는 사용 중이 아니다")
    void deletedBusinessNoIsFree() {
        String businessNo = CustomerSchemaTest.randomBusinessNo();
        long id = insertWithBusinessNo(businessNo);
        jdbc.update("UPDATE customer SET is_deleted = TRUE, deleted_at = now() WHERE customer_id = ?", id);

        assertThat(customerMapper.existsByBusinessNo(businessNo, null)).isFalse();
    }

    @Test
    @DisplayName("삭제된 거래처는 상세·목록·건수에서 빠진다")
    void deletedExcluded() {
        long alive = customer("살아있는 미용실", null, null);
        long deleted = customer("삭제된 미용실", null, null);
        jdbc.update("UPDATE customer SET is_deleted = TRUE, deleted_at = now() WHERE customer_id = ?", deleted);

        assertThat(customerMapper.findById(deleted)).isEmpty();
        assertThat(ids(cond(null, null))).containsExactly(alive);
        assertThat(customerMapper.count(cond(null, null))).isEqualTo(1);
    }

    @Test
    @DisplayName("검색어: 상호·대표자명·거래처 코드 부분 일치(대소문자 무시), % _ 는 글자 그대로 찾는다 (이스케이프)")
    void keywordSearch() {
        long spring = customer("헤어살롱 Bom", "김민희", null);
        long summer = customer("여름 헤어", "박서준", null);
        long percent = customer("100%_살롱", null, null);
        String summerCode = jdbc.queryForObject("SELECT customer_code FROM customer WHERE customer_id = ?", String.class, summer);

        assertThat(ids(cond("bom", null))).containsExactly(spring);
        assertThat(ids(cond("서준", null))).containsExactly(summer);
        assertThat(ids(cond(summerCode, null))).containsExactly(summer);
        assertThat(ids(cond("헤어", null))).containsExactly(spring, summer);
        assertThat(ids(cond("%_", null))).containsExactly(percent);
        assertThat(ids(cond("_", null))).containsExactly(percent);
    }

    @Test
    @DisplayName("상태 필터: ACTIVE / INACTIVE, 지역 필터는 정확히 일치")
    void statusAndRegionFilter() {
        long active = customer("거래중 미용실", null, null);
        long inactive = customer("비활성 미용실", null, null);
        jdbc.update("UPDATE customer SET status = 'INACTIVE' WHERE customer_id = ?", inactive);

        assertThat(ids(cond(null, CustomerStatus.ACTIVE))).containsExactly(active);
        assertThat(ids(cond(null, CustomerStatus.INACTIVE))).containsExactly(inactive);
        assertThat(customerMapper.count(new CustomerSearchCondition(null, region + "X", null))).isZero();
        assertThat(customerMapper.count(new CustomerSearchCondition(null, region.substring(0, 4), null))).isZero();
    }

    @Test
    @DisplayName("정렬·페이지: 상호 내림차순·등록일 오름차순, LIMIT/OFFSET 으로 나눠 읽는다")
    void sortAndPage() {
        long a = customer("가 미용실", null, null);
        long b = customer("다 미용실", null, null);
        long c = customer("나 미용실", null, null);

        assertThat(ids(cond(null, null))).containsExactly(a, b, c); // 기본: 코드(= 등록 순)
        assertThat(customerMapper.search(cond(null, null), new Sort<>(CustomerSortColumn.SALON_NAME, SortDirection.DESC), 10, 0))
                .extracting(CustomerRow::customerId).containsExactly(b, c, a);
        assertThat(customerMapper.search(cond(null, null), new Sort<>(CustomerSortColumn.CREATED_AT, SortDirection.ASC), 10, 0))
                .extracting(CustomerRow::customerId).containsExactly(a, b, c); // 같은 트랜잭션이라 일시가 같으면 ID 순 (S-034)
        assertThat(customerMapper.search(cond(null, null), BY_CODE, 2, 1))
                .extracting(CustomerRow::customerId).containsExactly(b, c);
    }

    // ===== 수정 · 상태 · 논리 삭제 (T04-02) =====

    @Test
    @DisplayName("사업자번호 사용 여부: 자기 자신은 빼고 본다 (수정할 때 내 번호 그대로 저장 가능)")
    void existsByBusinessNoExcludingSelf() {
        String businessNo = CustomerSchemaTest.randomBusinessNo();
        long mine = insertWithBusinessNo(businessNo);

        assertThat(customerMapper.existsByBusinessNo(businessNo, mine)).isFalse();
        assertThat(customerMapper.existsByBusinessNo(businessNo, mine + 1)).isTrue();
    }

    @Test
    @DisplayName("수정: 모든 정보 칼럼을 바꾸고(빈 값은 null) 수정 시각·수정자를 남긴다, 코드·상태는 그대로")
    void update() {
        long id = customer("옛 이름", "김민희", "01012345678");
        jdbc.update("UPDATE customer SET status = 'INACTIVE' WHERE customer_id = ?", id);
        String code = customerMapper.findById(id).orElseThrow().customerCode();

        int changed = customerMapper.update(id, new CustomerValues("새 이름", null, null, "021234567", null, "06236",
                "서울 강남구", "3층", region, "메모"), NOW, 5L);

        CustomerRow row = customerMapper.findById(id).orElseThrow();
        assertThat(changed).isEqualTo(1);
        assertThat(row.salonName()).isEqualTo("새 이름");
        assertThat(row.ownerName()).isNull();
        assertThat(row.ownerPhone()).isNull();
        assertThat(row.salonTel()).isEqualTo("021234567");
        assertThat(row.zipCode()).isEqualTo("06236");
        assertThat(row.memo()).isEqualTo("메모");
        assertThat(row.customerCode()).isEqualTo(code);
        assertThat(row.status()).isEqualTo(CustomerStatus.INACTIVE);
        assertThat(row.updatedAt()).isEqualTo(NOW);
        assertThat(jdbc.queryForObject("SELECT updated_by FROM customer WHERE customer_id = ?", Long.class, id)).isEqualTo(5L);
    }

    @Test
    @DisplayName("상태 변경: INACTIVE ↔ ACTIVE, 수정자 기록 / 없는 거래처 0행")
    void updateStatus() {
        long id = customer("상태 미용실", null, null);

        assertThat(customerMapper.updateStatus(id, CustomerStatus.INACTIVE, NOW, 5L)).isEqualTo(1);
        assertThat(customerMapper.findById(id).orElseThrow().status()).isEqualTo(CustomerStatus.INACTIVE);
        assertThat(customerMapper.updateStatus(id, CustomerStatus.ACTIVE, NOW, 5L)).isEqualTo(1);
        assertThat(customerMapper.findById(id).orElseThrow().status()).isEqualTo(CustomerStatus.ACTIVE);
        assertThat(customerMapper.updateStatus(-1L, CustomerStatus.ACTIVE, NOW, 5L)).isZero();
    }

    @Test
    @DisplayName("논리 삭제: 삭제 표시·일시·삭제자, 이후 상세·수정·상태 변경·재삭제는 0행, 사업자번호는 다른 거래처가 다시 쓸 수 있다")
    void softDelete() {
        String businessNo = CustomerSchemaTest.randomBusinessNo();
        long id = insertWithBusinessNo(businessNo);

        assertThat(customerMapper.softDelete(id, NOW, 5L)).isEqualTo(1);

        Map<String, Object> row = jdbc.queryForMap("SELECT is_deleted, deleted_by FROM customer WHERE customer_id = ?", id);
        assertThat(row.get("is_deleted")).isEqualTo(true);
        assertThat(row.get("deleted_by")).isEqualTo(5L);
        assertThat(customerMapper.findById(id)).isEmpty();
        assertThat(customerMapper.softDelete(id, NOW, 5L)).isZero();
        assertThat(customerMapper.updateStatus(id, CustomerStatus.INACTIVE, NOW, 5L)).isZero();
        assertThat(customerMapper.update(id, new CustomerValues("x", null, null, null, null, null, null, null, region, null),
                NOW, 5L)).isZero();
        assertThat(customerMapper.existsByBusinessNo(businessNo, null)).isFalse();
    }

    // ===== 도우미 =====

    /** 이 테스트 지역에 거래처를 등록한다 — 코드는 실제 채번처럼 시퀀스로 (등록 순 = 코드 순) */
    private long customer(String salonName, String ownerName, String ownerPhone) {
        CustomerInsertParam param = new CustomerInsertParam("C-" + String.format("%04d", customerMapper.nextCodeSeq()),
                salonName, ownerName, ownerPhone, null, null, null, null, null, region, null, 1L);
        customerMapper.insert(param);
        return param.getCustomerId();
    }

    private long insertWithBusinessNo(String businessNo) {
        CustomerInsertParam param = new CustomerInsertParam(CustomerSchemaTest.randomCode(), "사업자 미용실", null, null, null,
                businessNo, null, null, null, region, null, 1L);
        customerMapper.insert(param);
        return param.getCustomerId();
    }

    /** 이 테스트 지역 안에서의 검색 조건 */
    private CustomerSearchCondition cond(String keyword, CustomerStatus status) {
        return new CustomerSearchCondition(LikePattern.escape(keyword), region, status);
    }

    private List<Long> ids(CustomerSearchCondition condition) {
        return customerMapper.search(condition, BY_CODE, 100, 0).stream().map(CustomerRow::customerId).toList();
    }
}
