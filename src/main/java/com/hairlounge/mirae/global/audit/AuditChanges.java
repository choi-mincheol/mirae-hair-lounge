package com.hairlounge.mirae.global.audit;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * 감사 로그 상세(detail) 만들기 — T08-01 (명세: docs/tables/audit_log.md, 2026-12-08 사용자 결정 3).
 *
 * <p>저장 모양: {@code {"target": {대상 식별 정보}, "changes": {"항목": {"before": …, "after": …}}, 그 밖의 값…}}</p>
 * <ul>
 *   <li>{@link #target} — 대상이 무엇인지 (코드·이름). 나중에 대상이 지워져도 알아볼 수 있게</li>
 *   <li>{@link #change} — <b>바뀐 항목만</b> 변경 전·후. 같으면 남기지 않는다 (금액은 {@code compareTo} 로 비교)</li>
 *   <li>{@link #changeMasked} — 개인정보(휴대폰·대표자명 등)는 마스킹한 값으로</li>
 *   <li>{@link #changeHidden} — 자유 입력(메모 등)은 값 없이 "바뀌었음" 만 (개인정보가 섞일 수 있으므로)</li>
 *   <li>{@link #value} — 그 밖의 참고 값 (취소 사유, 품목 수 등)</li>
 * </ul>
 *
 * <p><b>비밀 값 차단 (ISMS L-4)</b>: 이름에 {@code password}·{@code hash}·{@code token}·{@code secret} 이 들어간 항목은
 * (목록·중첩 맵 안까지) 넣을 수 없다 → {@link IllegalArgumentException}. 실수로 비밀번호 해시를 기록하는 일을 코드에서 막는다.</p>
 */
public final class AuditChanges {

    /** 감사 로그에 넣을 수 없는 항목 이름 조각 (소문자 비교) */
    static final List<String> FORBIDDEN_KEY_PARTS = List.of("password", "hash", "token", "secret");

    private final Map<String, Object> target = new LinkedHashMap<>();
    private final Map<String, Object> changes = new LinkedHashMap<>();
    private final Map<String, Object> values = new LinkedHashMap<>();

    private AuditChanges() {
    }

    /** 빈 상세 */
    public static AuditChanges create() {
        return new AuditChanges();
    }

    /** 대상 식별 정보 (코드·이름 등). null 값은 넣지 않는다 */
    public AuditChanges target(String key, Object value) {
        checkKey(key);
        if (value != null) {
            target.put(key, checked(value));
        }
        return this;
    }

    /** 바뀐 항목의 변경 전·후 — 같으면 아무것도 남기지 않는다 */
    public AuditChanges change(String field, Object before, Object after) {
        checkKey(field);
        if (!same(before, after)) {
            Map<String, Object> pair = new LinkedHashMap<>();
            pair.put("before", checked(before));
            pair.put("after", checked(after));
            changes.put(field, pair);
        }
        return this;
    }

    /** 개인정보 항목의 변경 전·후 — 원문으로 비교하고 마스킹한 값으로 남긴다 */
    public AuditChanges changeMasked(String field, String before, String after, UnaryOperator<String> mask) {
        checkKey(field);
        if (!Objects.equals(before, after)) {
            Map<String, Object> pair = new LinkedHashMap<>();
            pair.put("before", before == null ? null : mask.apply(before));
            pair.put("after", after == null ? null : mask.apply(after));
            changes.put(field, pair);
        }
        return this;
    }

    /** 자유 입력 항목(메모 등) — 값은 남기지 않고 바뀌었다는 사실만 */
    public AuditChanges changeHidden(String field, Object before, Object after) {
        checkKey(field);
        if (!same(before, after)) {
            changes.put(field, Map.of("changed", true));
        }
        return this;
    }

    /** 그 밖의 참고 값 (null 은 넣지 않는다) */
    public AuditChanges value(String key, Object value) {
        checkKey(key);
        if (value != null) {
            values.put(key, checked(value));
        }
        return this;
    }

    /** 바뀐 항목이 하나라도 있는가 (수정 요청이지만 실제로 바뀐 것이 없으면 기록하지 않을 때) */
    public boolean hasChanges() {
        return !changes.isEmpty();
    }

    /** 저장할 모양 — 빈 묶음은 빼고, 모두 비었으면 null (기록기가 JSON 으로 바꾼다. 테스트가 기록 내용을 확인할 때도 쓴다) */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        if (!target.isEmpty()) {
            map.put("target", target);
        }
        if (!changes.isEmpty()) {
            map.put("changes", changes);
        }
        map.putAll(values);
        return map.isEmpty() ? null : map;
    }

    private static boolean same(Object before, Object after) {
        if (before instanceof BigDecimal b && after instanceof BigDecimal a) {
            return b.compareTo(a) == 0;
        }
        return Objects.equals(before, after);
    }

    /** 값 안의 맵 키까지 비밀 값 이름이 없는지 확인하고 그대로 돌려준다 */
    private static Object checked(Object value) {
        if (value instanceof Map<?, ?> map) {
            map.forEach((k, v) -> {
                checkKey(String.valueOf(k));
                checked(v);
            });
        } else if (value instanceof Collection<?> list) {
            list.forEach(AuditChanges::checked);
        }
        return value;
    }

    private static void checkKey(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        for (String part : FORBIDDEN_KEY_PARTS) {
            if (lower.contains(part)) {
                throw new IllegalArgumentException("감사 로그에 비밀 값 항목을 넣을 수 없습니다: " + key);
            }
        }
    }
}
