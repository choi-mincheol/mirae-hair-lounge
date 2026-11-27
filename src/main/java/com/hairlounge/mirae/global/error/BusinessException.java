package com.hairlounge.mirae.global.error;

import java.util.Objects;

/**
 * 업무 규칙 위반을 알리는 공통 예외. (T00-03)
 *
 * <p>Service 계층에서 "대상 없음(404)", "중복(409)", "상태 충돌(409)" 같은 업무 오류를 만나면 이 예외를 던진다.
 * {@link GlobalExceptionHandler} 가 {@link ErrorCode} 의 상태 코드와 문구로 ProblemDetail 응답을 만든다.</p>
 *
 * <pre>{@code
 * // 기본 문구 사용
 * throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
 * // 상황에 맞는 상세 문구 지정 (사용자에게 그대로 보이므로 비밀번호·개인정보 원문을 넣지 않는다)
 * throw new BusinessException(ErrorCode.PRODUCT_CODE_DUPLICATED, "이미 사용 중인 상품코드입니다: " + code);
 * }</pre>
 *
 * <p>예외 메시지(= detail)는 응답 본문에 노출되므로 내부 구현 정보(SQL, 클래스명 등)를 담지 않는다. (ISMS W-6)</p>
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    /**
     * 오류 코드의 기본 안내 문구로 예외를 만든다.
     *
     * @param errorCode 오류 코드 (null 불가)
     */
    public BusinessException(ErrorCode errorCode) {
        this(errorCode, null);
    }

    /**
     * 상세 문구를 직접 지정해 예외를 만든다.
     *
     * @param errorCode 오류 코드 (null 불가)
     * @param detail    사용자에게 보여줄 상세 문구 (ProblemDetail detail). null 이면 오류 코드의 기본 문구
     */
    public BusinessException(ErrorCode errorCode, String detail) {
        super(resolveDetail(errorCode, detail));
        this.errorCode = errorCode;
    }

    /**
     * 예외 메시지(= 응답 detail)를 정한다.
     * 코드 없이 던지면 응답 상태를 정할 수 없으므로, 개발 단계에서 바로 드러나도록 즉시 실패시킨다.
     */
    private static String resolveDetail(ErrorCode errorCode, String detail) {
        Objects.requireNonNull(errorCode, "errorCode 는 null 일 수 없습니다.");
        return detail != null ? detail : errorCode.getDefaultDetail();
    }

    /** 응답 상태·코드를 결정하는 오류 코드 */
    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
