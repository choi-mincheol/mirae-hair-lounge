package com.hairlounge.mirae.domain.sales.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 판매 등록·수정 요청의 공통 항목 (T06-02). 서비스가 같은 규칙으로 검사·계산한다 ({@code SalesOrderCommandService.prepare}).
 * 필드 형식 검증은 각 요청 record 의 어노테이션에 있다.
 */
public interface SalesOrderInput {

    Long customerId();

    LocalDate orderDate();

    String memo();

    List<SalesOrderItemRequest> items();
}
