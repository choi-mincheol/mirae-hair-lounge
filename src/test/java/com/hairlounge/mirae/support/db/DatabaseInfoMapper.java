package com.hairlounge.mirae.support.db;

import org.apache.ibatis.annotations.Mapper;

/**
 * MyBatis 연결 구성을 검증하기 위한 <b>테스트 전용</b> Mapper. (T00-04)
 *
 * <p>아직 업무 테이블이 없으므로, DB 접속 정보만 조회하는 Mapper 로 다음 설정이 실제로 동작하는지 확인한다.</p>
 * <ul>
 *   <li>{@code @Mapper} 인터페이스 자동 등록</li>
 *   <li>XML 위치({@code mybatis.mapper-locations=classpath:mapper/**}/*.xml) — XML 은 src/test/resources/mapper/support/</li>
 *   <li>snake_case 컬럼 → record camelCase 인자 매핑(이름 기반 생성자 매핑)</li>
 *   <li>커넥션 기본 스키마(hikari.schema=mirae)와 접속 계정(mirae_app)</li>
 * </ul>
 */
@Mapper
public interface DatabaseInfoMapper {

    /** 현재 접속 계정·스키마·서버 버전을 조회한다. (SQL: mapper/support/DatabaseInfoMapper.xml) */
    DatabaseInfo selectDatabaseInfo();

    /**
     * 조회 결과.
     *
     * @param serverVersionNum PostgreSQL 버전 숫자 (예: 18.7 → 180007)
     */
    record DatabaseInfo(String currentUserName, String currentSchemaName, int serverVersionNum) {
    }
}
