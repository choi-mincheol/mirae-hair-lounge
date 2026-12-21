package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderSortColumn;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderExportRequest;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderExportRow;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderSearchCondition;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.common.CsvFile;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.SearchPeriod;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.util.CsvWriter;
import com.hairlounge.mirae.global.util.Masking;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 판매 목록 CSV 다운로드 — T09-04 (설계: docs/menus/M05-sales.md F-SAL-08, 다운로드 공통 규칙 M09 1.2).
 *
 * <p>순서: 입력 검사(사유·기간) → 조회(최대 2만 줄 + 1) → <b>감사 로그(별도 트랜잭션)</b> → CSV. 감사 로그 기록이 실패하면
 * 예외가 그대로 나가 파일을 주지 않는다 (개인정보 원문 조회와 같은 규칙, ISMS P-3·L-2).</p>
 * <p>권한: 로그인 사용자 누구나 — 목록 화면에서 이미 보는 데이터와 같다 (2026-12-11 사용자 결정 2).</p>
 */
@Service
@Transactional(readOnly = true)
public class SalesOrderExportService {

    /** 한 번에 내려받을 수 있는 최대 줄 수 (넘으면 400 — 기간을 줄이게) */
    static final int MAX_ROWS = 20_000;

    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Map<SalesOrderStatus, String> STATUS_LABEL = Map.of(
            SalesOrderStatus.DRAFT, "임시 저장", SalesOrderStatus.CONFIRMED, "확정", SalesOrderStatus.CANCELED, "취소");
    static final List<String> HEADER = List.of("판매일", "판매번호", "상태", "거래처 코드", "상호", "사업자번호", "품목 수",
            "공급가액", "세액", "합계", "확정 일시", "취소 일시");

    private final SalesOrderMapper orderMapper;
    private final AuditLogger auditLogger;

    public SalesOrderExportService(SalesOrderMapper orderMapper, AuditLogger auditLogger) {
        this.orderMapper = orderMapper;
        this.auditLogger = auditLogger;
    }

    /**
     * 판매 목록 CSV.
     *
     * @param actorId 내려받는 사용자 (감사 로그 행위자)
     * @throws BusinessException 400 {@code INVALID_INPUT} — 기타 사유 비어 있음(reason.text), 기간 없음(from/to),
     *                           시작일 &gt; 종료일·1년 초과, 허용 외 정렬, 2만 줄 초과(from)
     */
    public CsvFile export(long actorId, SalesOrderExportRequest request) {
        request.reason().check();
        if (request.from() == null || request.to() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail(request.from() == null ? "from" : "to", "내려받을 판매일 기간을 입력해 주세요.")));
        }
        SearchPeriod.check(request.from(), request.to(), SalesOrderQueryService.MAX_PERIOD);
        Sort<SalesOrderSortColumn> sort = Sort.parse(request.sort(), SalesOrderSortColumn.class, SalesOrderQueryService.DEFAULT_SORT);
        SalesOrderSearchCondition condition = new SalesOrderSearchCondition(LikePattern.escape(request.keyword()),
                request.customerId(), request.status(), request.from(), request.to());

        List<SalesOrderExportRow> rows = orderMapper.exportRows(condition, sort, MAX_ROWS + 1);
        if (rows.size() > MAX_ROWS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail("from",
                    "내려받을 판매가 " + String.format("%,d", MAX_ROWS) + "건을 넘습니다. 기간을 줄여 주세요.")));
        }

        Map<String, Object> conditions = new LinkedHashMap<>();
        conditions.put("from", request.from());
        conditions.put("to", request.to());
        conditions.put("keyword", request.keyword());
        conditions.put("customerId", request.customerId());
        conditions.put("status", request.status());
        auditLogger.recordSeparately(actorId, AuditAction.DOWNLOAD, AuditTargetType.SALES_ORDER, null,
                request.reason().auditDetail(conditions, rows.size()));

        CsvWriter csv = CsvWriter.withHeader(HEADER);
        rows.forEach(r -> csv.row(Arrays.asList(r.orderDate().toString(), r.orderNo(), STATUS_LABEL.get(r.status()),
                r.customerCode(), r.salonName(), Masking.formatBusinessNo(r.businessNo()), r.itemCount(),
                r.supplyAmount(), r.vatAmount(), r.totalAmount(), dateTime(r.confirmedAt()), dateTime(r.canceledAt()))));
        String fileName = "판매목록_" + request.from().format(FILE_DATE) + "-" + request.to().format(FILE_DATE) + ".csv";
        return new CsvFile(fileName, csv.toBytes(), csv.rowCount());
    }

    /** 일시 → 한국 시각 "yyyy-MM-dd HH:mm" (없으면 null → 빈칸) */
    static String dateTime(OffsetDateTime value) {
        return value == null ? null : value.atZoneSameInstant(BusinessTime.ZONE).format(DATE_TIME);
    }
}
