package com.hairlounge.mirae.global.error;

import org.springframework.http.ProblemDetail;

import java.net.URI;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 오류 응답 본문(ProblemDetail, RFC 9457)을 만드는 유틸리티. (T00-03, 설계: docs/02-architecture.md 5장)
 *
 * <p>{@link GlobalExceptionHandler}(컨트롤러 안 예외)와 {@link GlobalErrorController}(컨트롤러 밖 오류)가
 * 모두 이 클래스를 사용하므로, 어떤 경로로 오류가 나도 응답 모양이 똑같다.</p>
 *
 * <pre>{@code
 * {
 *   "type": "/problems/invalid-input",
 *   "title": "입력값 오류",
 *   "status": 400,
 *   "detail": "입력값을 확인해 주세요.",
 *   "instance": "/api/v1/products",
 *   "code": "INVALID_INPUT",
 *   "timestamp": "2026-11-27T10:15:30+09:00",
 *   "errors": [ { "field": "salePrice", "reason": "0 이상이어야 합니다" } ]
 * }
 * }</pre>
 */
public final class ProblemDetailFactory {

    /** 응답 일시 형식 (ISO-8601, 오프셋 포함) — docs/04-api-spec.md 공통 규칙 */
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private ProblemDetailFactory() {
        // 정적 메서드만 제공하는 유틸리티 클래스이므로 인스턴스 생성을 막는다.
    }

    /**
     * 오류 코드의 기본 문구로 ProblemDetail 을 만든다.
     *
     * @param errorCode 오류 코드
     * @param path      요청 경로 (쿼리스트링 제외)
     */
    public static ProblemDetail of(ErrorCode errorCode, String path) {
        return of(errorCode, errorCode.getDefaultDetail(), path, List.of());
    }

    /**
     * 상세 문구와 필드 오류 목록을 지정해 ProblemDetail 을 만든다. 상태 코드는 오류 코드의 상태를 따른다.
     *
     * @param errorCode 오류 코드
     * @param detail    상세 문구 (null 이면 오류 코드의 기본 문구)
     * @param path      요청 경로 (쿼리스트링 제외)
     * @param errors    필드별 검증 실패 목록 (없으면 빈 목록)
     */
    public static ProblemDetail of(ErrorCode errorCode, String detail, String path, List<FieldErrorDetail> errors) {
        return build(errorCode.getStatus().value(), errorCode, detail, path, errors);
    }

    /**
     * 실제 HTTP 상태 코드는 그대로 유지하고, 코드·문구는 상태에 대응하는 공통 오류 코드로 채운다.
     *
     * <p>Spring MVC 표준 예외나 /error 처럼 상태 코드만 알고 있을 때 사용한다.
     * 예) 406 은 공통 코드 매핑이 없어 code 는 INVALID_INPUT 이지만, status 는 406 을 그대로 응답한다.
     * (HTTP 의미를 왜곡하지 않기 위함)</p>
     *
     * @param status HTTP 상태 코드 값
     * @param path   요청 경로 (쿼리스트링 제외)
     * @param errors 필드별 검증 실패 목록 (없으면 빈 목록)
     */
    public static ProblemDetail forStatus(int status, String path, List<FieldErrorDetail> errors) {
        ErrorCode errorCode = ErrorCode.fromStatus(status);
        return build(status, errorCode, errorCode.getDefaultDetail(), path, errors);
    }

    /**
     * ProblemDetail 의 표준 필드와 확장 필드(code, timestamp, errors)를 채운다.
     * errors 는 비어 있어도 항상 포함해, 프론트엔드가 존재 여부를 따로 검사하지 않아도 되게 한다.
     */
    private static ProblemDetail build(int status, ErrorCode errorCode, String detail, String path,
                                       List<FieldErrorDetail> errors) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setType(URI.create(errorCode.getType()));
        problem.setTitle(errorCode.getTitle());
        problem.setDetail(detail != null ? detail : errorCode.getDefaultDetail());
        problem.setInstance(toUri(path));
        problem.setProperty("code", errorCode.name());
        // 초 단위까지만 기록 (밀리초는 사용자/운영자 확인에 불필요)
        problem.setProperty("timestamp",
                OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(TIMESTAMP_FORMAT));
        problem.setProperty("errors", errors != null ? List.copyOf(errors) : List.of());
        return problem;
    }

    /**
     * 요청 경로를 instance URI 로 바꾼다.
     * 서블릿이 돌려주는 경로는 보통 인코딩된 상태라 그대로 URI 가 되지만,
     * 잘못된 문자가 섞인 비정상 요청이면 오류 응답 생성 자체가 실패하지 않도록 instance 를 생략한다.
     */
    private static URI toUri(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        try {
            return URI.create(path);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
