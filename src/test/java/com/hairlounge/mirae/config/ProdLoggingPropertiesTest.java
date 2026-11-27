package com.hairlounge.mirae.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 운영(prod) 프로파일의 로그 파일 롤링 설정 검증 테스트. (T00-02)
 *
 * <p>검증 목적</p>
 * <ul>
 *   <li>개인 PC 디스크 보호를 위한 로그 보관 정책(파일당 크기, 보관 일수, 전체 용량 상한)이
 *       실수로 삭제되거나 변경되지 않았는지 빌드 단계에서 확인한다.</li>
 * </ul>
 *
 * <p>설계 메모: prod 프로파일로 스프링 컨텍스트를 띄우면 테스트 실행마다 {@code ~/.mirae/logs} 에
 * 실제 로그 파일이 생성되는 부작용이 있다. 그래서 컨텍스트 없이 {@code application-prod.yml} 만
 * Spring Boot 의 YAML 로더로 직접 읽어 값을 확인한다.</p>
 */
class ProdLoggingPropertiesTest {

    /** prod 설정 파일을 읽은 결과 (파일 하나에 문서가 하나이므로 첫 번째만 사용) */
    private static PropertySource<?> prodProperties;

    @BeforeAll
    static void loadProdYaml() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application-prod", new ClassPathResource("application-prod.yml"));
        assertThat(sources).as("application-prod.yml 이 클래스패스에 있어야 한다").isNotEmpty();
        prodProperties = sources.getFirst();
    }

    @Test
    @DisplayName("운영 로그 전체 보관 용량 상한은 1GB 이다")
    void totalSizeCapIs1GB() {
        // 상한이 없으면(Boot 기본값 0B) 로그 폭증 시 디스크를 계속 차지하므로 반드시 설정되어 있어야 한다.
        assertThat(dataSize("logging.logback.rollingpolicy.total-size-cap"))
                .isEqualTo(DataSize.ofGigabytes(1));
    }

    @Test
    @DisplayName("운영 로그 파일 하나의 최대 크기는 10MB 이다")
    void maxFileSizeIs10MB() {
        assertThat(dataSize("logging.logback.rollingpolicy.max-file-size"))
                .isEqualTo(DataSize.ofMegabytes(10));
    }

    @Test
    @DisplayName("운영 로그는 30일간 보관한다")
    void maxHistoryIs30Days() {
        assertThat(property("logging.logback.rollingpolicy.max-history")).isEqualTo("30");
    }

    /**
     * 설정 값을 문자열로 읽는다. 키가 없으면 테스트를 실패시켜 어떤 설정이 빠졌는지 바로 알 수 있게 한다.
     */
    private static String property(String key) {
        Object value = prodProperties.getProperty(key);
        assertThat(value).as("prod 설정에 '%s' 가 있어야 한다", key).isNotNull();
        return value.toString();
    }

    /**
     * 용량 설정 값을 {@link DataSize} 로 변환한다.
     * "1GB" / "1024MB" 처럼 표기가 달라도 같은 용량이면 같다고 판단하기 위해 문자열이 아닌 용량으로 비교한다.
     */
    private static DataSize dataSize(String key) {
        return DataSize.parse(property(key));
    }
}
