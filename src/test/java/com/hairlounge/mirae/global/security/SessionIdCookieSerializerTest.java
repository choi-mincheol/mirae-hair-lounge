package com.hairlounge.mirae.global.security;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link SessionIdCookieSerializer} 단위 테스트. (T11-01 — 조작된 세션 쿠키로 DB 오류(500)를 내지 못하게)
 *
 * <p>실제 요청에서 401 이 되는지는 {@code SecurityRulesIntegrationTest#tamperedSessionCookieRejected} 에서 확인한다.</p>
 */
class SessionIdCookieSerializerTest {

    private static final String SESSION_ID = "5ba3422d-5f9d-4a37-8424-321c5b20edf5";

    private final SessionIdCookieSerializer serializer = new SessionIdCookieSerializer();

    @Test
    @DisplayName("정상 쿠키(세션 ID 의 Base64) → 세션 ID 그대로")
    void validSessionId() {
        assertThat(serializer.readCookieValues(request(encode(SESSION_ID)))).containsExactly(SESSION_ID);
    }

    @Test
    @DisplayName("풀면 NUL·제어 문자·다른 글자가 나오는 값, 길이가 다른 값, Base64 가 아닌 값은 모두 버린다 (로그인하지 않은 요청)")
    void invalidValuesAreDropped() {
        for (String decoded : List.of("\u0000" + SESSION_ID.substring(1), SESSION_ID + "x", SESSION_ID.toUpperCase(),
                "' OR 1=1 --", "")) {
            assertThat(serializer.readCookieValues(request(encode(decoded)))).as(decoded).isEmpty();
        }
        assertThat(serializer.readCookieValues(request("!!not-base64!!"))).isEmpty();
    }

    @Test
    @DisplayName("같은 이름의 쿠키가 여러 개면 형식이 맞는 것만 남긴다")
    void keepsOnlyValidAmongMany() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("SESSION", encode("broken\u0000")), new Cookie("SESSION", encode(SESSION_ID)));

        assertThat(serializer.readCookieValues(request)).containsExactly(SESSION_ID);
    }

    private static MockHttpServletRequest request(String cookieValue) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("SESSION", cookieValue));
        return request;
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
