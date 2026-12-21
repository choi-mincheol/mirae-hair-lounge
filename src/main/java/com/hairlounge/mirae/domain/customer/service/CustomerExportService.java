package com.hairlounge.mirae.domain.customer.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerSortColumn;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerExportRequest;
import com.hairlounge.mirae.domain.customer.mapper.CustomerMapper;
import com.hairlounge.mirae.domain.customer.mapper.CustomerRow;
import com.hairlounge.mirae.domain.customer.mapper.CustomerSearchCondition;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.common.CsvFile;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.util.CsvWriter;
import com.hairlounge.mirae.global.util.Masking;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.hairlounge.mirae.global.util.Texts.blankToNull;

/**
 * 거래처 목록 CSV 다운로드 — T09-04b (설계: docs/menus/M04-customer.md F-CUS-06, 공통 규칙 M09 1.4, ISMS P-3).
 *
 * <p><b>개인정보는 목록 화면과 같이 마스킹한 값만</b> — 대표자명 {@code 김*수}, 대표자 휴대폰 {@code 010-****-5678}.
 * 원문 다운로드는 없다. 주소·메모는 넣지 않는다 (목록에 없고, 1인 미용실은 주소가 개인 주소일 수 있으며 메모는 자유 입력).
 * 사업자번호·매장 전화는 사업장 정보라 그대로 (하이픈).</p>
 * <p>목록 SQL(`search`)을 그대로 쓴다 — 같은 조건·같은 정렬, 한도 + 1 줄.</p>
 */
@Service
@Transactional(readOnly = true)
public class CustomerExportService {

    /** 한 번에 내려받을 수 있는 최대 거래처 수 */
    static final int MAX_ROWS = 20_000;

    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final Map<CustomerStatus, String> STATUS_LABEL = Map.of(CustomerStatus.ACTIVE, "거래중", CustomerStatus.INACTIVE, "거래중지");
    static final List<String> HEADER = List.of("거래처 코드", "상호", "대표자명", "대표자 휴대폰", "매장 전화", "사업자번호", "지역",
            "상태", "등록일");

    private final CustomerMapper customerMapper;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public CustomerExportService(CustomerMapper customerMapper, AuditLogger auditLogger, Clock clock) {
        this.customerMapper = customerMapper;
        this.auditLogger = auditLogger;
        this.clock = clock;
    }

    /**
     * 거래처 목록 CSV.
     *
     * @param actorId 내려받는 사용자 (감사 로그 행위자)
     * @throws BusinessException 400 {@code INVALID_INPUT} — 기타 사유 비어 있음(reason.text), 허용 외 정렬, 2만 곳 초과(keyword)
     */
    public CsvFile export(long actorId, CustomerExportRequest request) {
        request.reason().check();
        Sort<CustomerSortColumn> sort = Sort.parse(request.sort(), CustomerSortColumn.class, CustomerQueryService.DEFAULT_SORT);
        String region = blankToNull(request.region());
        CustomerSearchCondition condition = new CustomerSearchCondition(LikePattern.escape(request.keyword()), region, request.status());

        List<CustomerRow> rows = customerMapper.search(condition, sort, MAX_ROWS + 1, 0);
        if (rows.size() > MAX_ROWS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail("keyword",
                    "내려받을 거래처가 " + String.format("%,d", MAX_ROWS) + "곳을 넘습니다. 검색 조건을 좁혀 주세요.")));
        }

        Map<String, Object> conditions = new LinkedHashMap<>();
        conditions.put("keyword", request.keyword());
        conditions.put("region", region);
        conditions.put("status", request.status());
        auditLogger.recordSeparately(actorId, AuditAction.DOWNLOAD, AuditTargetType.CUSTOMER, null,
                request.reason().auditDetail(conditions, rows.size()));

        CsvWriter csv = CsvWriter.withHeader(HEADER);
        rows.forEach(r -> csv.row(Arrays.asList(r.customerCode(), r.salonName(), Masking.name(r.ownerName()),
                Masking.phone(r.ownerPhone()), Masking.formatPhone(r.salonTel()), Masking.formatBusinessNo(r.businessNo()),
                r.region(), STATUS_LABEL.get(r.status()),
                r.createdAt() == null ? null : r.createdAt().atZoneSameInstant(BusinessTime.ZONE).toLocalDate().toString())));
        String fileName = "거래처목록_" + BusinessTime.today(clock).format(FILE_DATE) + ".csv";
        return new CsvFile(fileName, csv.toBytes(), csv.rowCount());
    }
}
