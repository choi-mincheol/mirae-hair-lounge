package com.hairlounge.mirae.global.error;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 서블릿 오류 처리 경로(/error)를 담당하는 컨트롤러. (T00-03, 설계: docs/02-architecture.md 5장)
 *
 * <p><b>언제 호출되나:</b> {@link GlobalExceptionHandler} 가 처리하지 못한 오류가 생기면
 * 서블릿 컨테이너(Tomcat)가 요청을 /error 로 다시 보낸다(error dispatch). 예)</p>
 * <ul>
 *   <li>없는 URL 요청(404), 지원하지 않는 메서드(405) — 컨트롤러를 찾기 전 단계의 오류</li>
 *   <li>화면 컨트롤러({@code @Controller})에서 발생한 예외</li>
 *   <li>서블릿 필터에서 발생한 예외</li>
 * </ul>
 *
 * <p><b>응답 형식 결정:</b> 원래 요청 경로가 {@code /api/} 로 시작하면 ProblemDetail(JSON),
 * 그 외(화면 요청)는 공통 오류 페이지({@code templates/error/4xx.html}, {@code 5xx.html})로 응답한다.
 * Accept 헤더가 아닌 경로로 정하는 이유: API 는 브라우저 주소창으로 열어도 항상 같은 JSON 형식이어야
 * 프론트엔드(api.js)와 검토자가 예측하기 쉽기 때문이다.</p>
 *
 * <p>Spring Boot 기본 {@code BasicErrorController} 를 대체한다. ({@link ErrorController} 빈이 있으면 기본 빈은 생성되지 않음)
 * Boot 내부 클래스를 상속하지 않고 인터페이스만 구현해, Boot 버전업 시 패키지 이동 영향을 받지 않게 했다.
 * 기본 오류 페이지(Whitelabel)와 스택트레이스·예외 메시지는 어떤 경우에도 노출되지 않는다. (ISMS W-6)</p>
 */
@Controller
@RequestMapping("${server.error.path:/error}")
public class GlobalErrorController implements ErrorController {

    private static final Logger log = LoggerFactory.getLogger(GlobalErrorController.class);

    /** API 요청을 구분하는 경로 접두사 (docs/04-api-spec.md Base URL /api/v1) */
    private static final String API_PATH_PREFIX = "/api/";

    /** error dispatch 응답용 Content-Type (charset 명시 — {@link #problemResponse} 참고) */
    private static final MediaType PROBLEM_JSON_UTF8 =
            new MediaType(MediaType.APPLICATION_PROBLEM_JSON, StandardCharsets.UTF_8);

    /**
     * 오류 응답을 만든다. 원래 요청의 HTTP 메서드와 상관없이 처리해야 하므로 메서드를 제한하지 않는다.
     *
     * @return API 요청이면 {@code ResponseEntity<ProblemDetail>}, 화면 요청이면 오류 페이지 {@link ModelAndView}
     */
    @RequestMapping
    public Object handleError(HttpServletRequest request) {
        int status = resolveStatus(request);
        String path = resolvePath(request);
        logIfServerError(status, path, request);

        if (isApiRequest(request, path)) {
            return problemResponse(status, path);
        }
        return errorPage(status);
    }

    /**
     * API 요청용: ProblemDetail 응답.
     *
     * <p>Content-Type 에 charset=UTF-8 을 <b>직접</b> 지정한다.
     * error dispatch 때는 Tomcat 이 응답을 초기화(문자 인코딩 포함)하고, 인코딩 필터(CharacterEncodingFilter)는
     * ERROR dispatch 에서 다시 실행되지 않으므로 {@code spring.servlet.encoding.force} 설정이 적용되지 않는다.
     * charset 이 없으면 브라우저가 인코딩을 추측해 한글 detail/title 이 깨진다.</p>
     */
    private ResponseEntity<ProblemDetail> problemResponse(int status, String path) {
        ProblemDetail body = ProblemDetailFactory.forStatus(status, path, List.of());
        return ResponseEntity.status(status).contentType(PROBLEM_JSON_UTF8).body(body);
    }

    /**
     * 화면 요청용: 공통 오류 페이지. 5xx 는 error/5xx, 그 외는 error/4xx 템플릿을 사용한다.
     * 화면에는 상태 코드와 공통 오류 코드의 안내 문구만 전달한다. (예외 메시지 미전달)
     */
    private ModelAndView errorPage(int status) {
        ErrorCode errorCode = ErrorCode.fromStatus(status);
        ModelAndView mav = new ModelAndView(status >= 500 ? "error/5xx" : "error/4xx");
        mav.setStatus(HttpStatus.valueOf(status));
        mav.addObject("status", status);
        mav.addObject("title", errorCode.getTitle());
        mav.addObject("message", errorCode.getDefaultDetail());
        return mav;
    }

    /**
     * 오류 상태 코드를 구한다.
     * 사용자가 /error 주소를 직접 연 경우처럼 상태 정보가 없으면 "없는 페이지"로 보고 404 로 응답한다.
     * 표준 HTTP 상태가 아닌 값이면 서버 오류(500)로 본다.
     */
    private int resolveStatus(HttpServletRequest request) {
        Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        if (!(status instanceof Integer code)) {
            return HttpStatus.NOT_FOUND.value();
        }
        return HttpStatus.resolve(code) != null ? code : HttpStatus.INTERNAL_SERVER_ERROR.value();
    }

    /** 오류가 난 원래 요청 경로(쿼리스트링 제외). 직접 /error 를 연 경우는 현재 경로를 사용한다. */
    private String resolvePath(HttpServletRequest request) {
        Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        return uri instanceof String s ? s : request.getRequestURI();
    }

    /** 원래 요청 경로가 /api/ 로 시작하면 API 요청으로 본다. (컨텍스트 경로가 있으면 그 뒤를 기준으로 판단) */
    private boolean isApiRequest(HttpServletRequest request, String path) {
        return path != null && path.startsWith(request.getContextPath() + API_PATH_PREFIX);
    }

    /**
     * 5xx 오류는 원인 예외와 함께 ERROR 로그를 남긴다.
     * 여기까지 온 예외는 {@link GlobalExceptionHandler} 를 거치지 않았으므로(필터·화면 컨트롤러 등) 이곳이 유일한 기록 지점이다.
     * 4xx(없는 URL 등)는 흔한 일이라 로그를 남기지 않는다.
     */
    private void logIfServerError(int status, String path, HttpServletRequest request) {
        if (status >= 500) {
            Object exception = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
            if (exception instanceof Throwable throwable) {
                log.error("처리되지 않은 오류: status={}, uri={}", status, path, throwable);
            } else {
                log.error("처리되지 않은 오류: status={}, uri={}", status, path);
            }
        }
    }
}
