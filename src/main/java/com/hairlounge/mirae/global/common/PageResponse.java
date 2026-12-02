package com.hairlounge.mirae.global.common;

import java.util.List;
import java.util.function.Function;

/**
 * 목록 조회 공통 페이지 응답. (T02-01, 규격: docs/04-api-spec.md 1장)
 *
 * <pre>{ "content": [...], "page": 0, "size": 20, "totalElements": 135, "totalPages": 7 }</pre>
 *
 * @param content       현재 페이지의 항목
 * @param page          페이지 번호 (0부터)
 * @param size          페이지 크기
 * @param totalElements 전체 항목 수
 * @param totalPages    전체 페이지 수 (항목이 없으면 0)
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public PageResponse {
        content = List.copyOf(content);
    }

    /** 조회 결과와 전체 건수로 만든다 */
    public static <T> PageResponse<T> of(List<T> content, PageRequest request, long totalElements) {
        int totalPages = (int) ((totalElements + request.size() - 1) / request.size());
        return new PageResponse<>(content, request.page(), request.size(), totalElements, totalPages);
    }

    /** 항목을 다른 형태로 바꾼다 (페이지 정보는 그대로) */
    public <R> PageResponse<R> map(Function<T, R> mapper) {
        return new PageResponse<>(content.stream().map(mapper).toList(), page, size, totalElements, totalPages);
    }
}
