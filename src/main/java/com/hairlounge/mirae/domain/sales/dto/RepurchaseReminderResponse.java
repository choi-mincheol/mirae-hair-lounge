package com.hairlounge.mirae.domain.sales.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 재구매 알림 응답 (T09-03). 예상일 순으로 앞의 몇 곳만 {@code content} 에 담고, 전체 대상 수는 {@code totalCount}.
 *
 * @param baseDate   기준일 (한국 날짜)
 * @param fromDate   계산에 쓴 판매 기간의 시작일 (기준일 6개월 전)
 * @param totalCount 대상 거래처 전체 수
 * @param content    예상일이 이른(오래 지난) 순 최대 10곳
 */
public record RepurchaseReminderResponse(LocalDate baseDate, LocalDate fromDate, int totalCount, List<RepurchaseReminderItem> content) {
}
