package com.hairlounge.mirae.global.error;

/**
 * 입력 검증 실패 시 ProblemDetail {@code errors[]} 배열의 항목. (T00-03)
 *
 * <pre>{@code
 * "errors": [ { "field": "salePrice", "reason": "0 이상이어야 합니다" } ]
 * }</pre>
 *
 * <p><b>입력값(rejectedValue)은 일부러 담지 않는다.</b>
 * 비밀번호 같은 민감한 값이 검증에 실패했을 때 응답·로그로 원문이 새어 나가는 것을 막기 위함이다. (ISMS W-6, L-4)</p>
 *
 * @param field  검증에 실패한 필드(또는 파라미터) 이름. 객체 단위 검증 실패는 객체 이름
 * @param reason 실패 사유 (Bean Validation 메시지, 요청 Locale 기준)
 */
public record FieldErrorDetail(String field, String reason) {
}
