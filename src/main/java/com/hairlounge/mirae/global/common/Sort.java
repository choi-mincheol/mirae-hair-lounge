package com.hairlounge.mirae.global.common;

import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 정렬 조건 — 허용 목록 enum 컬럼 + 방향. (T02-01, 규격: docs/04-api-spec.md 1장 {@code sort=컬럼,asc|desc})
 *
 * @param column    정렬 컬럼 (허용 목록 enum)
 * @param direction 정렬 방향
 */
public record Sort<C extends Enum<C> & SortColumn>(C column, SortDirection direction) {

    public Sort {
        Objects.requireNonNull(column, "column");
        Objects.requireNonNull(direction, "direction");
    }

    /**
     * {@code sort} 쿼리 파라미터를 해석한다.
     *
     * <ul>
     *   <li>비어 있으면 기본 정렬</li>
     *   <li>{@code 컬럼} 또는 {@code 컬럼,asc|desc} — 방향을 빼면 오름차순</li>
     *   <li>허용 목록에 없는 컬럼·잘못된 방향 → 400 {@code INVALID_INPUT} (errors[].field = sort)</li>
     * </ul>
     *
     * @param raw         요청 값 (null 가능)
     * @param type        허용 목록 enum 타입
     * @param defaultSort 값이 없을 때의 정렬
     */
    public static <C extends Enum<C> & SortColumn> Sort<C> parse(String raw, Class<C> type, Sort<C> defaultSort) {
        if (raw == null || raw.isBlank()) {
            return defaultSort;
        }
        String[] parts = raw.split(",", -1);
        if (parts.length > 2) {
            throw invalid(type);
        }
        C column = Arrays.stream(type.getEnumConstants())
                .filter(c -> c.property().equals(parts[0].trim()))
                .findFirst()
                .orElseThrow(() -> invalid(type));
        SortDirection direction = SortDirection.ASC;
        if (parts.length == 2) {
            try {
                direction = SortDirection.valueOf(parts[1].trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw invalid(type);
            }
        }
        return new Sort<>(column, direction);
    }

    /** 허용 컬럼 목록을 알려주는 400 오류 (입력값은 담지 않는다) */
    private static <C extends Enum<C> & SortColumn> BusinessException invalid(Class<C> type) {
        String allowed = String.join(", ", Arrays.stream(type.getEnumConstants()).map(SortColumn::property).toList());
        return new BusinessException(ErrorCode.INVALID_INPUT, null,
                List.of(new FieldErrorDetail("sort", "정렬은 " + allowed + " 중 하나와 asc 또는 desc 로 지정해 주세요.")));
    }
}
