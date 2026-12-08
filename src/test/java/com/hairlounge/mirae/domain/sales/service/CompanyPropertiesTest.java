package com.hairlounge.mirae.domain.sales.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link CompanyProperties} 테스트 — 공급자(우리 회사) 정보의 값 정리와 설정 파일 연결. (T06-05)
 */
class CompanyPropertiesTest {

    @Test
    @DisplayName("값 정리: 앞뒤 공백 제거, 사업자번호 10자리 → 123-45-67890, 숫자만 적은 전화 → 하이픈 형식, 상호·사업자번호가 있으면 설정됨")
    void normalizes() {
        CompanyProperties p = new CompanyProperties(" 미래미용마트 ", "123 45 67890", " 최대표 ", " 수원시 ", "0311234567");

        assertThat(p.name()).isEqualTo("미래미용마트");
        assertThat(p.businessNo()).isEqualTo("123-45-67890");
        assertThat(p.ownerName()).isEqualTo("최대표");
        assertThat(p.address()).isEqualTo("수원시");
        assertThat(p.tel()).isEqualTo("031-123-4567");
        assertThat(p.isConfigured()).isTrue();
    }

    @Test
    @DisplayName("이미 하이픈을 넣었거나 형식에 맞지 않는 값은 적은 그대로 (예: 대표번호 1588-0000)")
    void keepsUnformattableValues() {
        CompanyProperties p = new CompanyProperties("미래", "123-45-67890", null, null, "1588-0000");

        assertThat(p.businessNo()).isEqualTo("123-45-67890");
        assertThat(p.tel()).isEqualTo("1588-0000");
    }

    @Test
    @DisplayName("비어 있는 항목은 null (명세서에 '(설정 필요)'), 상호나 사업자번호가 없으면 설정 안 됨 — 그래도 예외 없이 만들어진다")
    void blankBecomesNullAndNotConfigured() {
        CompanyProperties empty = new CompanyProperties("", "  ", null, "", " ");

        assertThat(empty.name()).isNull();
        assertThat(empty.businessNo()).isNull();
        assertThat(empty.ownerName()).isNull();
        assertThat(empty.address()).isNull();
        assertThat(empty.tel()).isNull();
        assertThat(empty.isConfigured()).isFalse();
        assertThat(new CompanyProperties("미래", null, null, null, null).isConfigured()).isFalse();
    }

    @Test
    @DisplayName("application.yml: 값은 저장소에 없고 mirae.env 의 MIRAE_COMPANY_* 참조뿐 (기본값 빈 값 — 없어도 기동)")
    void applicationYmlReferencesEnvFile() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load("application.yml", new ClassPathResource("application.yml"));
        PropertySource<?> yml = sources.getFirst();

        assertThat(String.valueOf(yml.getProperty("mirae.company.name"))).isEqualTo("${MIRAE_COMPANY_NAME:}");
        assertThat(String.valueOf(yml.getProperty("mirae.company.business-no"))).isEqualTo("${MIRAE_COMPANY_BUSINESS_NO:}");
        assertThat(String.valueOf(yml.getProperty("mirae.company.owner-name"))).isEqualTo("${MIRAE_COMPANY_OWNER_NAME:}");
        assertThat(String.valueOf(yml.getProperty("mirae.company.address"))).isEqualTo("${MIRAE_COMPANY_ADDRESS:}");
        assertThat(String.valueOf(yml.getProperty("mirae.company.tel"))).isEqualTo("${MIRAE_COMPANY_TEL:}");
    }
}
