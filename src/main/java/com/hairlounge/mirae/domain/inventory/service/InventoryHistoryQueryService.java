package com.hairlounge.mirae.domain.inventory.service;

import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.dto.InventoryHistoryResponse;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionMapper;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryTransactionSearchCondition;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 재고 이력 조회 (로그인 사용자). (T05-03 — F-INV-04, 설계: docs/menus/M06-inventory.md 3장)
 *
 * <p>최신순 고정. 삭제된 옵션·상품의 이력도 보여 준다 (원장 — 지워지지 않는다).
 * 기간은 날짜(한국 시간)로 받아 [시작일 00:00, 종료일 다음 날 00:00) 시각 범위로 바꾼다 — DB 는 UTC 로 저장한다.</p>
 */
@Service
@Transactional(readOnly = true)
public class InventoryHistoryQueryService {

    /** 업무 날짜 기준 시간대 (사용자가 고르는 "날짜" 는 한국 날짜) */
    static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final InventoryTransactionMapper transactionMapper;

    public InventoryHistoryQueryService(InventoryTransactionMapper transactionMapper) {
        this.transactionMapper = transactionMapper;
    }

    /**
     * 재고 이력 목록.
     *
     * @param keyword 상품명·상품코드·옵션명·옵션 코드 부분 일치 (공백뿐이면 무시)
     * @param skuId   옵션 하나만
     * @param txnType 유형 하나만
     * @param from    시작일 (포함, 없으면 처음부터)
     * @param to      종료일 (포함, 없으면 끝까지)
     * @throws BusinessException 400 {@code INVALID_INPUT} — 시작일이 종료일보다 늦음 / 기간이 1년 초과 (둘 다 줬을 때)
     */
    public PageResponse<InventoryHistoryResponse> search(String keyword, Long skuId, InventoryTxnType txnType,
                                                         LocalDate from, LocalDate to, PageRequest page) {
        checkPeriod(from, to);
        InventoryTransactionSearchCondition condition = new InventoryTransactionSearchCondition(
                LikePattern.escape(keyword), skuId, txnType, startOf(from), to == null ? null : startOf(to.plusDays(1)));

        long total = transactionMapper.count(condition);
        List<InventoryHistoryResponse> content = total == 0 ? List.of()
                : transactionMapper.search(condition, page.size(), page.offset());
        return PageResponse.of(content, page, total);
    }

    /**
     * 이력 한 건 (등록 응답의 Location 대상).
     *
     * @throws BusinessException 404 {@code RESOURCE_NOT_FOUND} — 없는 이력
     */
    public InventoryHistoryResponse detail(long txnId) {
        return transactionMapper.findById(txnId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "요청한 재고 이력을 찾을 수 없습니다."));
    }

    /** 시작일 ≤ 종료일, 기간 최대 1년 (예: 2026-01-01 ~ 2027-01-01 까지) */
    private static void checkPeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            return;
        }
        if (from.isAfter(to)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("from", "시작일은 종료일보다 늦을 수 없습니다.")));
        }
        if (to.isAfter(from.plusYears(1))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("to", "조회 기간은 최대 1년입니다.")));
        }
    }

    /** 그 날짜의 00:00 (한국 시간) */
    private static OffsetDateTime startOf(LocalDate date) {
        return date == null ? null : date.atStartOfDay(BUSINESS_ZONE).toOffsetDateTime();
    }
}
