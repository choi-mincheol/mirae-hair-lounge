package com.hairlounge.mirae.domain.sales.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 판매·판매 품목 SQL. (T06-01, 명세: docs/tables/sales_order.md·sales_order_item.md, XML: mapper/sales/SalesOrderMapper.xml)
 */
@Mapper
public interface SalesOrderMapper {

    /**
     * 판매를 등록한다 (상태 DRAFT). 등록 후 {@code param.getOrderId()} 에 생성된 ID 가 채워진다.
     *
     * @throws org.springframework.dao.DuplicateKeyException 판매번호가 겹칠 때 (채번이 원자적이라 정상 흐름에서는 없음)
     */
    int insert(SalesOrderInsertParam param);

    /**
     * 판매 품목을 한 문장으로 등록한다.
     *
     * @param items 비어 있으면 안 된다 (판매 품목은 1개 이상)
     */
    int insertItems(@Param("orderId") long orderId, @Param("items") List<SalesOrderItemValues> items);
}
