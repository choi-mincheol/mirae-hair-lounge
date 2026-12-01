package com.hairlounge.mirae.global.error;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ErrorCode} 단위 테스트. (T00-03)
 *
 * <p>검증 목적</p>
 * <ul>
 *   <li>HTTP 상태 → 공통 오류 코드 매핑이 설계(docs/02-architecture.md 5장)와 일치하는지</li>
 *   <li>ProblemDetail type 이 {@code /problems/kebab-case} 규칙으로 만들어지는지</li>
 * </ul>
 */
class ErrorCodeTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
            "400, INVALID_INPUT",
            "401, UNAUTHORIZED",
            "403, ACCESS_DENIED",
            "404, RESOURCE_NOT_FOUND",
            "405, METHOD_NOT_ALLOWED",
            "415, UNSUPPORTED_MEDIA_TYPE",
            "409, DUPLICATE_RESOURCE",
            "500, INTERNAL_ERROR",
            // 매핑이 없는 상태: 5xx 는 서버 오류, 드문 4xx 는 입력 오류로 본다
            "503, INTERNAL_ERROR",
            "406, INVALID_INPUT",
            "413, INVALID_INPUT"
    })
    @DisplayName("HTTP 상태 코드를 공통 오류 코드로 매핑한다")
    void fromStatus(int status, ErrorCode expected) {
        assertThat(ErrorCode.fromStatus(status)).isEqualTo(expected);
    }

    @Test
    @DisplayName("type 은 코드 이름을 소문자 kebab-case 로 바꿔 /problems/ 뒤에 붙인다")
    void typeIsKebabCaseOfName() {
        assertThat(ErrorCode.INVALID_INPUT.getType()).isEqualTo("/problems/invalid-input");
        assertThat(ErrorCode.RESOURCE_NOT_FOUND.getType()).isEqualTo("/problems/resource-not-found");
    }

    @Test
    @DisplayName("모든 오류 코드는 제목과 기본 문구를 가진다 (빈 문구로 응답하지 않기 위함)")
    void everyCodeHasTitleAndDetail() {
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(code.getTitle()).as("%s title", code).isNotBlank();
            assertThat(code.getDefaultDetail()).as("%s detail", code).isNotBlank();
            assertThat(code.getStatus()).as("%s status", code).isNotNull();
        }
    }
}
