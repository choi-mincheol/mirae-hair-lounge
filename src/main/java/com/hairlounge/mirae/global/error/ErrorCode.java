package com.hairlounge.mirae.global.error;

import org.springframework.http.HttpStatus;

import java.util.Locale;

/**
 * 애플리케이션 전체에서 사용하는 오류 코드 목록. (T00-03, 설계: docs/02-architecture.md 5장)
 *
 * <p>역할</p>
 * <ul>
 *   <li>오류 응답(ProblemDetail)의 {@code code}, {@code title}, {@code status}, 기본 {@code detail} 을 한 곳에서 정의한다.</li>
 *   <li>{@code type} 은 코드 이름에서 자동으로 만든다. 예) {@code PRODUCT_CODE_DUPLICATED → /problems/product-code-duplicated}</li>
 * </ul>
 *
 * <p>규칙</p>
 * <ul>
 *   <li>지금은 도메인과 무관한 <b>공통 코드</b>만 둔다. 도메인 코드(예: {@code PRODUCT_NOT_FOUND})는 각 도메인 task 에서 추가한다.</li>
 *   <li>{@code title}/{@code detail} 은 사용자에게 그대로 보이는 문구이므로 내부 구현 정보(클래스명, SQL 등)를 쓰지 않는다. (ISMS W-6)</li>
 *   <li>프론트엔드(api.js)는 문구가 아닌 {@code code} 로 분기하므로, 한 번 배포한 코드 이름은 바꾸지 않는다.</li>
 * </ul>
 */
public enum ErrorCode {

    // ===== 400 =====
    /** 입력 검증 실패, JSON 형식 오류, 파라미터 타입 불일치·누락 등 요청 자체가 잘못된 경우 */
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값 오류", "입력값을 확인해 주세요."),

    // ===== 400 (비밀번호 변경, T01-06) =====
    /** 새 비밀번호가 작성 규칙에 맞지 않음 — 위반 항목은 errors[] (ISMS A-2) */
    PASSWORD_POLICY_VIOLATION(HttpStatus.BAD_REQUEST, "비밀번호 규칙 위반", "새 비밀번호가 비밀번호 규칙에 맞지 않습니다."),
    /** 새 비밀번호와 확인 입력이 다름 */
    PASSWORD_CONFIRM_MISMATCH(HttpStatus.BAD_REQUEST, "비밀번호 확인 불일치", "새 비밀번호와 확인 입력이 같지 않습니다."),
    /**
     * 현재 비밀번호가 틀림. 설계(M01)는 401 이지만 400 으로 둔다 —
     * 화면 공통 JS(api.js)는 401 을 "로그인 필요"로 보고 로그인 화면으로 보내므로, 입력 실수에 로그아웃되는 것을 막기 위함 (T01-06)
     */
    CURRENT_PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "현재 비밀번호 불일치", "현재 비밀번호가 올바르지 않습니다."),
    /** 현재 비밀번호 또는 최근 사용한 비밀번호(직전 2개)를 다시 쓰려 함 (ISMS A-7) */
    PASSWORD_REUSED(HttpStatus.BAD_REQUEST, "사용할 수 없는 비밀번호", "현재 비밀번호나 최근에 사용한 비밀번호는 다시 쓸 수 없습니다."),

    // ===== 401 / 403 =====
    /** 로그인하지 않았거나 인증 정보가 만료된 경우 (실제 응답은 T01-04 의 인증 진입점에서 사용) */
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증 필요", "로그인이 필요합니다."),
    /** 로그인은 했으나 해당 기능의 권한이 없는 경우 */
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "권한 없음", "해당 기능을 사용할 권한이 없습니다."),
    /** 첫 로그인·비밀번호 초기화 후 비밀번호를 바꾸기 전에는 다른 기능을 쓸 수 없음 (ISMS A-6, T01-06) */
    PASSWORD_CHANGE_REQUIRED(HttpStatus.FORBIDDEN, "비밀번호 변경 필요", "비밀번호를 먼저 변경해 주세요."),

    // ===== 401 (인증 · 로그인, T01-03) =====
    /**
     * 로그인 실패 — 아이디 없음·비밀번호 불일치·비활성 계정·요청 과다를 <b>구분하지 않는다</b>. (ISMS A-5)
     * 어떤 아이디가 존재하는지, 비밀번호만 틀렸는지 알 수 없게 하기 위함이다.
     */
    LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "로그인 실패", "아이디 또는 비밀번호가 올바르지 않습니다."),
    /** 연속 로그인 실패로 계정 잠김 (남은 시간은 노출하지 않는다, ISMS A-4) */
    ACCOUNT_LOCKED(HttpStatus.UNAUTHORIZED, "계정 잠김",
            "로그인에 여러 번 실패해 계정이 잠겼습니다. 30분 뒤 다시 시도하거나 관리자에게 잠금 해제를 요청하세요."),

    // ===== 404 / 405 / 415 =====
    /** 요청한 URL 또는 대상이 없는 경우 (도메인별 "대상 없음"은 각 도메인 코드 사용) */
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "대상 없음", "요청한 대상을 찾을 수 없습니다."),
    /** 사용자 없음 (T02-01) */
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "사용자 없음", "요청한 사용자를 찾을 수 없습니다."),
    /** 없는 상품 카테고리 (T03-01) */
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "카테고리 없음", "요청한 카테고리를 찾을 수 없습니다."),
    /** 없는(또는 삭제된) 상품 (T03-02) */
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "상품 없음", "요청한 상품을 찾을 수 없습니다."),
    /** 없는(또는 삭제된, 또는 다른 상품의) 옵션 (T03-03) */
    PRODUCT_SKU_NOT_FOUND(HttpStatus.NOT_FOUND, "옵션 없음", "요청한 옵션을 찾을 수 없습니다."),
    /** 없는(또는 삭제된) 거래처 (T04-01) */
    CUSTOMER_NOT_FOUND(HttpStatus.NOT_FOUND, "거래처 없음", "요청한 거래처를 찾을 수 없습니다."),
    /** 없는(또는 삭제된) 옵션의 재고 (T05-01) */
    INVENTORY_NOT_FOUND(HttpStatus.NOT_FOUND, "재고 없음", "요청한 옵션의 재고를 찾을 수 없습니다."),
    /** 없는 판매 (T06-02) — DRAFT 를 삭제한 뒤에도 404 */
    SALES_ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "판매 없음", "요청한 판매를 찾을 수 없습니다."),
    /** 수금이 없거나 이미 삭제됨 (T09-01) */
    RECEIPT_NOT_FOUND(HttpStatus.NOT_FOUND, "수금 없음", "요청한 수금을 찾을 수 없습니다. 이미 삭제되었을 수 있습니다."),
    /** URL 은 있으나 지원하지 않는 HTTP 메서드로 요청한 경우 (예: 조회 전용 URL 에 DELETE) */
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식", "지원하지 않는 요청 방식입니다."),
    /** 지원하지 않는 Content-Type 으로 본문을 보낸 경우 (예: JSON API 에 form 데이터 전송) */
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 데이터 형식", "지원하지 않는 데이터 형식입니다."),

    // ===== 409 =====
    /**
     * 유일해야 하는 값이 이미 존재하는 경우. (T00-04)
     * DB 유일 제약(UNIQUE, PK) 위반({@code DuplicateKeyException})을 공통으로 변환할 때 사용한다.
     * 화면에서 사용자가 고칠 수 있도록 구체적인 안내가 필요하면 도메인 코드(예: {@code PRODUCT_CODE_DUPLICATED})를
     * Service 에서 미리 검사해 던진다. 이 코드는 동시 등록 같은 "사전 검사를 통과한 뒤의 충돌"을 위한 안전망이다.
     */
    DUPLICATE_RESOURCE(HttpStatus.CONFLICT, "중복된 데이터", "이미 등록된 데이터입니다. 입력값을 확인해 주세요."),
    /** 이미 쓰는 아이디 (T02-02) */
    LOGIN_ID_DUPLICATED(HttpStatus.CONFLICT, "아이디 중복", "이미 사용 중인 아이디입니다."),
    /** 마지막 남은 관리자를 일반 사용자로 바꾸거나 비활성화하려 함 (T02-02) */
    LAST_ADMIN_REQUIRED(HttpStatus.CONFLICT, "관리자 필요", "관리자가 최소 1명은 있어야 합니다. 다른 관리자를 먼저 지정해 주세요."),
    /** 본인 계정의 역할 변경·비활성화·비밀번호 초기화 (T02-02) */
    SELF_CHANGE_NOT_ALLOWED(HttpStatus.CONFLICT, "본인 계정 변경 불가",
            "본인 계정의 역할·상태는 바꿀 수 없고 비밀번호는 [비밀번호 변경] 메뉴에서 바꿔 주세요."),
    /** 이미 쓰는 카테고리 코드 (T03-01) — 코드는 상품코드 접두어라 카테고리마다 달라야 한다 */
    CATEGORY_CODE_DUPLICATED(HttpStatus.CONFLICT, "카테고리 코드 중복", "이미 사용 중인 카테고리 코드입니다."),
    /** 이미 쓰는 카테고리 이름 (T03-01) */
    CATEGORY_NAME_DUPLICATED(HttpStatus.CONFLICT, "카테고리 이름 중복", "이미 사용 중인 카테고리 이름입니다."),
    /** 상품이 연결된 카테고리 삭제 (T03-01) — 삭제된 상품도 이력 때문에 연결된 것으로 본다 */
    CATEGORY_IN_USE(HttpStatus.CONFLICT, "사용 중인 카테고리",
            "이 카테고리에 등록된 상품이 있어 삭제할 수 없습니다. 숨기려면 [사용 안 함]으로 바꿔 주세요."),
    /** 이미 쓰는 상품코드·옵션 코드 (T03-02) — 삭제된 상품·옵션의 코드도 재사용하지 않는다 */
    PRODUCT_CODE_DUPLICATED(HttpStatus.CONFLICT, "상품코드 중복", "이미 사용 중인 상품코드 또는 옵션 코드입니다."),
    /** 한 상품 안에서 옵션명 중복 (T03-02) — 대소문자를 구분하지 않는다 (7N/7n) */
    PRODUCT_OPTION_DUPLICATED(HttpStatus.CONFLICT, "옵션명 중복", "이 상품에 같은 이름의 옵션이 이미 있습니다."),
    /** 상품의 마지막 옵션만 삭제 (T03-03) — 상품에는 옵션(재고 단위)이 최소 1개 있어야 한다 */
    PRODUCT_SKU_REQUIRED(HttpStatus.CONFLICT, "마지막 옵션",
            "상품에는 옵션이 1개 이상 있어야 합니다. 상품을 없애려면 상품을 삭제해 주세요."),
    /** 옵션명 없는 기본 옵션이 있는 상품에 옵션 추가 (T03-03) — 옵션이 2개 이상이면 모두 옵션명이 있어야 한다 */
    PRODUCT_OPTION_NAME_REQUIRED(HttpStatus.CONFLICT, "옵션명 필요",
            "옵션명이 없는 기존 옵션이 있습니다. 기존 옵션에 옵션명을 먼저 붙인 뒤 옵션을 추가해 주세요."),
    /** 삭제되지 않은 다른 거래처가 이미 쓰는 사업자등록번호 (T04-01, F-CUS-01) */
    BUSINESS_NO_DUPLICATED(HttpStatus.CONFLICT, "사업자번호 중복", "이미 등록된 사업자등록번호입니다. 거래처 목록에서 확인해 주세요."),
    /** 재고가 남은 상품·옵션 삭제 (T05-01, F-PRD-06) — 먼저 재고 조정으로 0 개를 만든다. 실제 문구에는 옵션 코드·수량을 담는다 */
    PRODUCT_HAS_STOCK(HttpStatus.CONFLICT, "재고 있음", "재고가 남아 있어 삭제할 수 없습니다. 재고 조정으로 0 개를 만든 뒤 삭제해 주세요."),
    /** 비활성 거래처에 판매 등록 (T06-01, F-SAL-01) — 거래중으로 바꾼 뒤 등록한다 */
    CUSTOMER_INACTIVE(HttpStatus.CONFLICT, "비활성 거래처", "비활성 거래처에는 판매를 등록할 수 없습니다. 거래처를 거래중으로 바꾼 뒤 등록해 주세요."),
    /** 판매중지된 옵션을 판매 품목에 넣음 (T06-01, F-SAL-01) — 어느 줄인지는 errors[] (items[n].skuId) */
    PRODUCT_SKU_STOPPED(HttpStatus.CONFLICT, "판매중지 옵션", "판매중지된 옵션은 판매할 수 없습니다. 품목을 확인해 주세요."),
    /** 판매 상태에서 허용되지 않는 작업 (T06-02 확정·취소 건 수정·삭제, T06-03 상태 전이) — 실제 문구는 작업별로 담는다 */
    INVALID_ORDER_STATUS(HttpStatus.CONFLICT, "처리할 수 없는 판매 상태", "지금 판매 상태에서는 할 수 없는 작업입니다. 판매 상태를 확인해 주세요."),
    /** 판매 이력이 있는 거래처 삭제 (T06-02, F-CUS-04) — 임시 저장·취소 건도 이력으로 본다. 비활성을 권한다 */
    CUSTOMER_HAS_ORDERS(HttpStatus.CONFLICT, "판매 이력 있음", "판매 이력이 있는 거래처는 삭제할 수 없습니다. 거래를 멈추려면 비활성으로 바꿔 주세요."),
    /** 수금 기록(삭제되지 않은 것)이 있는 거래처 삭제 (T09-01) — 미수금 계산이 거래처를 가리키므로 비활성을 권한다 */
    CUSTOMER_HAS_RECEIPTS(HttpStatus.CONFLICT, "수금 기록 있음", "수금 기록이 있는 거래처는 삭제할 수 없습니다. 거래를 멈추려면 비활성으로 바꿔 주세요."),
    /** 현재고보다 많이 줄이려 함 (T05-02 조정 감소, T06 판매 확정) — 실제 문구에는 현재고를 담는다 */
    INSUFFICIENT_STOCK(HttpStatus.CONFLICT, "재고 부족", "현재고보다 많이 줄일 수 없습니다. 재고를 확인해 주세요."),

    // ===== 500 =====
    /** 예상하지 못한 서버 오류. 원인은 서버 로그에만 남기고 사용자에게는 일반 문구만 보여준다. (ISMS W-6) */
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류", "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");

    /** ProblemDetail type 의 경로 접두사 */
    private static final String TYPE_PREFIX = "/problems/";

    private final HttpStatus status;
    private final String title;
    private final String defaultDetail;

    ErrorCode(HttpStatus status, String title, String defaultDetail) {
        this.status = status;
        this.title = title;
        this.defaultDetail = defaultDetail;
    }

    /** 이 오류의 HTTP 상태 코드 */
    public HttpStatus getStatus() {
        return status;
    }

    /** 오류 제목 (ProblemDetail title) — 짧은 한글 명사구 */
    public String getTitle() {
        return title;
    }

    /** 상세 문구를 따로 주지 않았을 때 사용하는 기본 안내 문구 (ProblemDetail detail) */
    public String getDefaultDetail() {
        return defaultDetail;
    }

    /**
     * ProblemDetail 의 type 값을 만든다.
     * 코드 이름을 소문자 kebab-case 로 바꿔 {@code /problems/} 뒤에 붙인다.
     * 예) {@code INVALID_INPUT → /problems/invalid-input}
     */
    public String getType() {
        return TYPE_PREFIX + name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /**
     * HTTP 상태 코드에 대응하는 공통 오류 코드를 찾는다.
     *
     * <p>Spring MVC 표준 예외(JSON 파싱 실패, 405 등)나 컨트롤러 밖에서 발생한 오류(/error)처럼
     * 우리 코드가 ErrorCode 를 직접 지정하지 못한 경우에 사용한다.</p>
     *
     * <p>도메인 코드가 늘어나면 같은 상태를 쓰는 코드가 여러 개 생기므로(예: 404 는 PRODUCT_NOT_FOUND 등),
     * enum 값을 순회하지 않고 공통 코드로 <b>고정 매핑</b>한다.
     * 매핑이 없는 상태는 5xx 이면 {@link #INTERNAL_ERROR}, 그 외(406, 413 등 드문 4xx)는 {@link #INVALID_INPUT} 으로 본다.</p>
     *
     * @param status HTTP 상태 코드 값
     * @return 대응하는 공통 오류 코드 (null 을 반환하지 않음)
     */
    public static ErrorCode fromStatus(int status) {
        return switch (status) {
            case 400 -> INVALID_INPUT;
            case 401 -> UNAUTHORIZED;
            case 403 -> ACCESS_DENIED;
            case 404 -> RESOURCE_NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 409 -> DUPLICATE_RESOURCE;
            default -> status >= 500 ? INTERNAL_ERROR : INVALID_INPUT;
        };
    }
}
