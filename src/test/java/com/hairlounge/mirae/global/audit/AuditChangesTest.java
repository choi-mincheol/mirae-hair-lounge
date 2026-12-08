package com.hairlounge.mirae.global.audit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link AuditChanges} 단위 테스트 — 감사 로그 상세의 모양·바뀐 항목만·마스킹·비밀 값 차단. (T08-01)
 */
class AuditChangesTest {

    @Test
    @DisplayName("모양: {target, changes, 참고 값…} — 바뀐 항목만 전·후로, 같은 값은 남기지 않는다")
    void shape() {
        Map<String, Object> map = AuditChanges.create()
                .target("loginId", "staff01")
                .change("role", "USER", "ADMIN")
                .change("userName", "김직원", "김직원")
                .value("itemCount", 2)
                .toMap();

        assertThat(map).containsOnlyKeys("target", "changes", "itemCount");
        assertThat(map.get("target")).isEqualTo(Map.of("loginId", "staff01"));
        assertThat(map.get("changes")).isEqualTo(Map.of("role", Map.of("before", "USER", "after", "ADMIN")));
        assertThat(map.get("itemCount")).isEqualTo(2);
    }

    @Test
    @DisplayName("금액은 자릿수가 달라도 같은 값이면 변경 아님 (1000 = 1000.00), null ↔ 값은 변경")
    void bigDecimalComparedByValue() {
        AuditChanges same = AuditChanges.create().change("total", new BigDecimal("1000"), new BigDecimal("1000.00"));
        assertThat(same.hasChanges()).isFalse();

        AuditChanges fromNull = AuditChanges.create().change("memo", null, "x");
        assertThat(fromNull.hasChanges()).isTrue();
        assertThat(fromNull.toMap().get("changes").toString()).contains("before=null");
    }

    @Test
    @DisplayName("개인정보는 원문으로 비교하고 마스킹한 값만 남긴다 / 자유 입력은 값 없이 '바뀌었음' 만")
    void maskedAndHidden() {
        Map<String, Object> map = AuditChanges.create()
                .changeMasked("ownerPhone", "01012345678", "01098765432", v -> v.substring(0, 3) + "****" + v.substring(7))
                .changeMasked("ownerName", "김민희", "김민희", v -> "*")
                .changeHidden("memo", "010-1111-2222 로 연락", "오후 납품")
                .toMap();

        assertThat(map.get("changes")).isEqualTo(Map.of(
                "ownerPhone", Map.of("before", "010****5678", "after", "010****5432"),
                "memo", Map.of("changed", true)));
        assertThat(map.toString()).doesNotContain("01012345678", "1111-2222", "오후 납품");
    }

    @Test
    @DisplayName("아무것도 없으면 null (detail 칸을 비운다), null 값은 넣지 않는다")
    void emptyIsNull() {
        assertThat(AuditChanges.create().toMap()).isNull();
        assertThat(AuditChanges.create().target("code", null).value("reason", null).toMap()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"password", "newPassword", "passwordHash", "hash", "accessToken", "jwtSecret", "TOKEN"})
    @DisplayName("비밀 값 이름(password·hash·token·secret, 대소문자 무관)은 어느 자리에도 넣을 수 없다 (ISMS L-4)")
    void forbiddenKeys(String key) {
        assertThatThrownBy(() -> AuditChanges.create().target(key, "v")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditChanges.create().change(key, "a", "b")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditChanges.create().changeHidden(key, "a", "b")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditChanges.create().value(key, "v")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("목록·중첩 맵 안의 비밀 값 이름도 막는다 (값이 같아 변경이 아니어도 이름은 검사)")
    void forbiddenNestedKeys() {
        assertThatThrownBy(() -> AuditChanges.create().value("rows", List.of(Map.of("passwordHash", "x"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditChanges.create().change("user", Map.of("a", Map.of("token", "t")), "b"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditChanges.create().change("password", "same", "same"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
