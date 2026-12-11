package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.domain.ProductSortColumn;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.dto.ProductExportRequest;
import com.hairlounge.mirae.domain.product.mapper.ProductExportRow;
import com.hairlounge.mirae.domain.product.mapper.ProductMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductSearchCondition;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 상품 목록 CSV 다운로드 — T09-04b (설계: docs/menus/M03-product.md F-PRD-08, 공통 규칙 M09 1.4).
 *
 * <p>옵션 1개 = 1줄 (재고·판매의 단위). 순서: 입력 검사(사유·정렬) → 조회(최대 2만 줄 + 1) → <b>감사 로그(별도 트랜잭션)</b> → CSV.
 * 기록이 실패하면 파일을 주지 않는다. <b>매입가 칸은 관리자에게만</b> — 목록 API 와 같은 규칙 (일반 사용자 파일에는 열 자체가 없다).</p>
 */
@Service
@Transactional(readOnly = true)
public class ProductExportService {

    /** 한 번에 내려받을 수 있는 최대 줄(옵션) 수 */
    static final int MAX_ROWS = 20_000;

    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final Map<ProductUnit, String> UNIT_LABEL = Map.of(
            ProductUnit.EA, "개", ProductUnit.BOTTLE, "병", ProductUnit.BOX, "박스", ProductUnit.SET, "세트");
    private static final Map<SkuStatus, String> STATUS_LABEL = Map.of(SkuStatus.ON_SALE, "판매중", SkuStatus.STOPPED, "판매중지");
    static final List<String> HEADER = List.of("카테고리", "상품코드", "상품명", "브랜드", "규격", "단위", "옵션 코드", "옵션명",
            "옵션 상태", "판매가", "안전재고");
    static final String PURCHASE_PRICE_HEADER = "매입가";

    private final ProductMapper productMapper;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public ProductExportService(ProductMapper productMapper, AuditLogger auditLogger, Clock clock) {
        this.productMapper = productMapper;
        this.auditLogger = auditLogger;
        this.clock = clock;
    }

    /**
     * 상품 목록 CSV.
     *
     * @param actorId           내려받는 사용자 (감사 로그 행위자)
     * @param showPurchasePrice 관리자면 true — 매입가 칸을 넣는다
     * @throws BusinessException 400 {@code INVALID_INPUT} — 기타 사유 비어 있음(reason.text), 허용 외 정렬, 2만 줄 초과(keyword)
     */
    public CsvFile export(long actorId, ProductExportRequest request, boolean showPurchasePrice) {
        request.reason().check();
        Sort<ProductSortColumn> sort = Sort.parse(request.sort(), ProductSortColumn.class, ProductQueryService.DEFAULT_SORT);
        ProductSearchCondition condition = new ProductSearchCondition(LikePattern.escape(request.keyword()),
                request.categoryId(), request.status());

        List<ProductExportRow> rows = productMapper.exportRows(condition, sort, MAX_ROWS + 1);
        if (rows.size() > MAX_ROWS) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail("keyword",
                    "내려받을 옵션이 " + String.format("%,d", MAX_ROWS) + "개를 넘습니다. 검색 조건을 좁혀 주세요.")));
        }

        Map<String, Object> conditions = new LinkedHashMap<>();
        conditions.put("keyword", request.keyword());
        conditions.put("categoryId", request.categoryId());
        conditions.put("status", request.status());
        conditions.put("purchasePrice", showPurchasePrice ? "포함" : null);
        auditLogger.recordSeparately(actorId, AuditAction.DOWNLOAD, AuditTargetType.PRODUCT, null,
                request.reason().auditDetail(conditions, rows.size()));

        List<String> header = new ArrayList<>(HEADER);
        if (showPurchasePrice) {
            header.add(PURCHASE_PRICE_HEADER);
        }
        CsvWriter csv = CsvWriter.withHeader(header);
        for (ProductExportRow r : rows) {
            List<Object> cells = new ArrayList<>(Arrays.asList(r.categoryName(), r.productCode(), r.productName(), r.brand(),
                    r.spec(), UNIT_LABEL.get(r.unit()), r.skuCode(), optionName(r), r.skuStatus() == null ? null : STATUS_LABEL.get(r.skuStatus()),
                    r.salePrice(), r.safetyStock()));
            if (showPurchasePrice) {
                cells.add(r.purchasePrice());
            }
            csv.row(cells);
        }
        String fileName = "상품목록_" + BusinessTime.today(clock).format(FILE_DATE) + ".csv";
        return new CsvFile(fileName, csv.toBytes(), csv.rowCount());
    }

    /** 옵션명 — 옵션이 있는데 이름이 없으면 기본 옵션 (옵션이 없는 상품은 빈칸) */
    private static String optionName(ProductExportRow row) {
        if (row.skuCode() == null) {
            return null;
        }
        return row.optionName() == null ? "(기본)" : row.optionName();
    }
}
