package com.hairlounge.mirae.global.common;

/**
 * 목록 조회 페이지 요청. (T02-01, 규격: docs/04-api-spec.md 1장 "목록 조회 공통 파라미터")
 *
 * <p>{@code page} 는 0부터 시작한다. {@code size} 는 1~{@value #MAX_SIZE} — 큰 값으로 한 번에 많은 행을 읽어
 * DB·메모리를 쓰는 요청을 막는다. 범위 검사는 컨트롤러의 파라미터 제약({@code @Min}/{@code @Max})이 먼저 하고,
 * 여기서도 한 번 더 확인해 잘못 만든 값이 SQL 로 가지 않게 한다.</p>
 *
 * @param page 페이지 번호 (0부터)
 * @param size 페이지 크기
 */
public record PageRequest(int page, int size) {

    /** 기본 페이지 크기 */
    public static final int DEFAULT_SIZE = 20;

    /** 최대 페이지 크기 */
    public static final int MAX_SIZE = 100;

    public PageRequest {
        if (page < 0) {
            throw new IllegalArgumentException("page 는 0 이상이어야 합니다.");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size 는 1~" + MAX_SIZE + " 이어야 합니다.");
        }
    }

    /** SQL OFFSET 값 (건너뛸 행 수). 큰 page 에서도 넘치지 않게 long 으로 계산 */
    public long offset() {
        return (long) page * size;
    }
}
