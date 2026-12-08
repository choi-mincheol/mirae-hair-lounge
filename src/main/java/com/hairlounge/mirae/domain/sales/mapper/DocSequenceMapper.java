package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.domain.DocSequenceType;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;

/**
 * 문서번호 채번 SQL. (T06-01, 명세: docs/tables/doc_sequence.md, XML: mapper/sales/DocSequenceMapper.xml)
 */
@Mapper
public interface DocSequenceMapper {

    /**
     * 그 종류·일자의 다음 번호 (그날 첫 번호는 1). upsert 한 문장이라 동시에 불러도 같은 번호가 나오지 않는다.
     * 같은 트랜잭션에서 여러 번 부를 수 있어 XML 에서 1차 캐시를 끈다 (S-043).
     */
    int next(@Param("type") DocSequenceType type, @Param("date") LocalDate date);
}
