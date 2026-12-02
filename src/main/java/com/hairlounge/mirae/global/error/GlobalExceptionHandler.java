package com.hairlounge.mirae.global.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * REST API 예외를 ProblemDetail(RFC 9457) 응답으로 변환하는 전역 예외 처리기. (T00-03, 설계: docs/02-architecture.md 5장)
 *
 * <p><b>적용 범위:</b> {@code @RestController}(= /api/v1/** API)에서 발생한 예외만 처리한다.
 * 화면 컨트롤러({@code @Controller})의 예외와 컨트롤러를 찾기 전 단계의 오류(없는 URL, 405 등)는
 * 서블릿 오류 처리(/error)를 거쳐 {@link GlobalErrorController} 가 처리한다.
 * → 브라우저에서 잘못된 화면 주소를 열었을 때 JSON 이 아닌 오류 페이지가 보이도록 하기 위함.</p>
 *
 * <p><b>처리 규칙</b></p>
 * <ul>
 *   <li>{@link BusinessException}: 오류 코드의 상태·문구로 응답</li>
 *   <li>입력 검증 실패({@code @Valid} 본문, {@code @Min} 등 파라미터): 400 + {@code errors[]} 에 필드별 사유</li>
 *   <li>Spring MVC 표준 예외(JSON 형식 오류, 타입 불일치, 파라미터 누락 등): 상태는 유지하되
 *       문구는 내부 파서 메시지를 버리고 공통 한글 문구로 교체 (내부 구현 노출 방지, ISMS W-6)</li>
 *   <li>DB 유일 제약 위반({@link DuplicateKeyException}): 409 {@code DUPLICATE_RESOURCE} (T00-04)</li>
 *   <li>그 밖의 모든 예외: 500 {@code INTERNAL_ERROR}. 원인은 서버 로그에만 남기고 응답에는 일반 문구만 노출</li>
 *   <li>Spring Security 인증·인가 예외: 직접 처리하지 않고 다시 던져 Security 필터(ExceptionTranslationFilter)가 401/403 으로 처리</li>
 * </ul>
 */
@RestControllerAdvice(annotations = RestController.class)
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    // 부모 클래스에 commons-logging 의 logger 필드가 있어 이름이 겹치지 않도록 log 로 둔다.
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 업무 규칙 위반 예외를 처리한다.
     *
     * <p>업무 오류(4xx)는 정상적인 업무 흐름의 일부이므로 DEBUG 로만 남긴다.
     * (사용자 실수가 많은 화면에서 운영 로그가 넘치지 않게 하기 위함)
     * 업무 예외에 5xx 코드를 쓴 경우는 장애로 보고 ERROR 로 남긴다.</p>
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetail> handleBusinessException(BusinessException ex, HttpServletRequest request) {
        ErrorCode errorCode = ex.getErrorCode();
        String path = request.getRequestURI();
        if (errorCode.getStatus().is5xxServerError()) {
            log.error("업무 처리 중 서버 오류: code={}, uri={}", errorCode, path, ex);
        } else {
            log.debug("업무 예외: code={}, uri={}", errorCode, path);
        }
        ProblemDetail body = ProblemDetailFactory.of(errorCode, ex.getMessage(), path, ex.getErrors());
        return ResponseEntity.status(errorCode.getStatus()).body(body);
    }

    /**
     * DB 유일 제약(UNIQUE, PK) 위반을 409 로 응답한다. (T00-04)
     *
     * <p>MyBatis(Spring JDBC)는 PostgreSQL 오류 코드 23505(unique_violation)를 {@link DuplicateKeyException} 으로 바꿔 던진다.
     * Service 에서 중복을 미리 검사하더라도, 두 사람이 동시에 같은 값을 등록하면 검사를 둘 다 통과할 수 있다.
     * 이때 DB 제약이 최종 방어선이 되며, 이 처리기가 없으면 사용자에게 500 "서버 오류"로 보이게 된다.</p>
     *
     * <p>예외 메시지에는 제약조건 이름·테이블명·SQL·입력값이 들어 있으므로 응답에는 공통 문구만 쓰고,
     * 원인 파악을 위해 서버 로그에는 예외 클래스명만 남긴다. (SQL 에 개인정보가 포함될 수 있어 메시지 원문은 남기지 않음, ISMS W-6, L-4)</p>
     */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ProblemDetail> handleDuplicateKey(DuplicateKeyException ex, HttpServletRequest request) {
        String path = request.getRequestURI();
        log.warn("DB 유일 제약 위반: uri={}, cause={}", path,
                ex.getMostSpecificCause().getClass().getSimpleName());
        ErrorCode errorCode = ErrorCode.DUPLICATE_RESOURCE;
        return ResponseEntity.status(errorCode.getStatus()).body(ProblemDetailFactory.of(errorCode, path));
    }

    /**
     * Spring Security 의 인증·인가 예외는 여기서 처리하지 않고 그대로 다시 던진다.
     *
     * <p>이 메서드가 없으면 {@code @PreAuthorize} 권한 거부 같은 예외가 아래의 {@link #handleUnexpectedException}
     * (Exception 전체)에 잡혀 <b>403/401 이 500 으로 바뀌는</b> 문제가 생긴다.
     * 같은 예외를 다시 던지면 Spring MVC 는 경고 없이 다음 단계로 넘기고,
     * Security 필터(ExceptionTranslationFilter)가 로그인 여부에 따라 401 또는 403 으로 응답한다.
     * 401/403 응답 본문 형식은 T01-04(인증 진입점·접근 거부 핸들러)에서 정한다.</p>
     */
    @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
    public void delegateSecurityException(RuntimeException ex) {
        throw ex;
    }

    /**
     * 위에서 처리하지 못한 모든 예외를 500 으로 응답한다.
     *
     * <p>예외 메시지에는 SQL, 내부 경로, 접속 정보 등이 들어 있을 수 있으므로 응답에는 절대 넣지 않고
     * 서버 로그에만 스택트레이스와 함께 남긴다. (ISMS W-6)</p>
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpectedException(Exception ex, HttpServletRequest request) {
        String path = request.getRequestURI();
        log.error("예상하지 못한 오류: uri={}", path, ex);
        return ResponseEntity.internalServerError().body(ProblemDetailFactory.of(ErrorCode.INTERNAL_ERROR, path));
    }

    /**
     * 부모 클래스가 처리하는 Spring MVC 표준 예외의 응답 본문을 우리 형식으로 바꾼다.
     *
     * <p>부모 클래스는 예외별로 상태 코드(400/405/415 등)와 헤더(예: 405 의 Allow)를 정해 이 메서드를 호출한다.
     * 상태 코드와 헤더는 그대로 두고, 본문만 {@link ProblemDetailFactory} 로 다시 만든다.
     * 부모가 만든 detail 에는 입력값이나 파서 내부 메시지가 섞일 수 있어 사용하지 않는다.</p>
     *
     * <p>입력 검증 예외(본문 {@code @Valid}, 파라미터 제약)는 필드별 사유를 {@code errors[]} 에 담는다.</p>
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        String path = resolvePath(request);
        if (statusCode.is5xxServerError()) {
            // 표준 예외라도 5xx(응답 변환 실패 등)는 서버 문제이므로 원인을 남긴다.
            log.error("요청 처리 중 서버 오류: status={}, uri={}", statusCode.value(), path, ex);
        } else {
            log.debug("잘못된 요청: status={}, uri={}, exception={}", statusCode.value(), path,
                    ex.getClass().getSimpleName());
        }
        ProblemDetail problem = ProblemDetailFactory.forStatus(statusCode.value(), path, extractFieldErrors(ex));
        // 부모의 공통 처리(이미 응답이 커밋된 경우 무시 등)를 그대로 이용한다.
        return super.handleExceptionInternal(ex, problem, headers, statusCode, request);
    }

    /**
     * 입력 검증 예외에서 필드별 실패 사유를 꺼낸다. 검증 예외가 아니면 빈 목록을 반환한다.
     *
     * <ul>
     *   <li>{@link MethodArgumentNotValidException}: {@code @Valid @RequestBody} 객체의 필드 검증 실패</li>
     *   <li>{@link HandlerMethodValidationException}: {@code @RequestParam @Min(1)} 처럼 메서드 파라미터에 직접 건 제약 위반</li>
     * </ul>
     * 입력값(rejectedValue)은 민감정보일 수 있으므로 꺼내지 않는다. ({@link FieldErrorDetail} 참고)
     */
    private List<FieldErrorDetail> extractFieldErrors(Exception ex) {
        List<FieldErrorDetail> errors = new ArrayList<>();
        if (ex instanceof MethodArgumentNotValidException manv) {
            BindingResult result = manv.getBindingResult();
            result.getFieldErrors().forEach(fe -> errors.add(new FieldErrorDetail(fe.getField(), fe.getDefaultMessage())));
            // 클래스 단위 제약(예: 비밀번호 확인 일치) 실패는 객체 이름을 필드로 사용한다.
            result.getGlobalErrors().forEach(ge -> errors.add(new FieldErrorDetail(ge.getObjectName(), ge.getDefaultMessage())));
        } else if (ex instanceof HandlerMethodValidationException hmve) {
            hmve.getParameterValidationResults().forEach(pr -> {
                String parameterName = pr.getMethodParameter().getParameterName();
                for (MessageSourceResolvable error : pr.getResolvableErrors()) {
                    errors.add(new FieldErrorDetail(parameterName, error.getDefaultMessage()));
                }
            });
        }
        return errors;
    }

    /** 요청 경로(쿼리스트링 제외)를 꺼낸다. 쿼리스트링에는 검색어 등 개인정보가 들어갈 수 있어 응답·로그에서 뺀다. */
    private String resolvePath(WebRequest request) {
        if (request instanceof ServletWebRequest servletWebRequest) {
            return servletWebRequest.getRequest().getRequestURI();
        }
        return null;
    }
}
