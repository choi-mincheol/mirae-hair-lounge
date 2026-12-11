/*
 * 공통 API 호출(fetch 래퍼) — T00-06 (설계: docs/02-architecture.md 6장, API 규격: docs/04-api-spec.md)
 *
 * 화면의 데이터 조회·저장은 모두 이 파일을 통해 REST API(/api/v1/**)를 호출한다.
 *
 * 사용 예
 *   const page = await api.get('/api/v1/products', { query: { page: 0, size: 20, keyword } });
 *   const created = await api.post('/api/v1/products', { productCode: 'PRM-001', ... });
 *   await api.delete(`/api/v1/products/${id}`);
 *   const file = await api.download('/api/v1/sales-order-exports', { from, to, reason });   // T09-04 CSV 파일 받기 (POST + CSRF)
 *
 *   try {
 *     await api.post('/api/v1/products', form, { silent: true });   // silent: 공통 알림을 띄우지 않고 화면에서 직접 처리
 *   } catch (e) {
 *     if (e instanceof api.ApiError && e.code === 'INVALID_INPUT') showFieldErrors(e.errors);   // [{ field, reason }]
 *   }
 *
 * 하는 일
 * 1. JSON 직렬화/역직렬화, Accept·Content-Type 헤더
 * 2. 변경 요청(POST/PUT/PATCH/DELETE)에 CSRF 토큰 헤더 자동 첨부 — 토큰은 layout 의 <meta name="_csrf"> (ISMS W-3)
 * 3. 오류 응답(ProblemDetail, RFC 9457)을 ApiError 로 바꿔 던지고, 공통 알림(notify.error)으로 title/detail 을 보여 줌
 * 4. 401(로그인 필요) → 로그인 화면으로 이동, 403 PASSWORD_CHANGE_REQUIRED → 비밀번호 변경 화면으로 이동 (T01-06)
 * 5. 응답이 15초 안에 없으면 중단(시간 초과), 네트워크 오류도 같은 방식으로 알림
 *
 * 보안
 * - 같은 출처(우리 서버)로만 요청한다. 외부 주소는 CSP(connect-src 'self')가 브라우저에서 차단한다.
 * - 오류 문구는 notify 가 textContent 로 출력한다. (XSS 방지)
 * - 프론트엔드 분기는 문구가 아닌 code(예: PRODUCT_CODE_DUPLICATED)로 한다. 문구는 바뀔 수 있다.
 */
(function (window, document) {
    'use strict';

    /** 응답 대기 최대 시간(ms) */
    const TIMEOUT_MS = 15000;

    /** 상태별 기본 안내 (서버가 ProblemDetail 을 주지 못한 경우 — 예: CSRF 거부, 프록시 오류) */
    const DEFAULT_PROBLEMS = {
        400: { title: '입력값 오류', detail: '입력값을 확인해 주세요.' },
        401: { title: '인증 필요', detail: '로그인이 필요합니다.' },
        403: { title: '권한 없음', detail: '해당 기능을 사용할 권한이 없습니다.' },
        404: { title: '대상 없음', detail: '요청한 대상을 찾을 수 없습니다.' },
        409: { title: '처리 불가', detail: '현재 상태에서는 처리할 수 없습니다.' },
        500: { title: '서버 오류', detail: '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.' }
    };

    /**
     * API 오류. ProblemDetail 의 필드를 그대로 담는다.
     * - status: HTTP 상태 코드 (네트워크 오류·시간 초과는 0)
     * - code:   오류 코드 (예: INVALID_INPUT, RESOURCE_NOT_FOUND, NETWORK_ERROR, TIMEOUT)
     * - title / detail: 사용자에게 보여 줄 제목과 안내
     * - errors: 입력 검증 실패 시 [{ field, reason }]
     * - body:   응답 본문 원본 (ProblemDetail 이 아닌 경우 확인용)
     */
    class ApiError extends Error {
        constructor({ status, code, title, detail, errors, body }) {
            super(detail || title || '요청을 처리하지 못했습니다.');
            this.name = 'ApiError';
            this.status = status;
            this.code = code || null;
            this.title = title || '오류';
            this.detail = detail || '';
            this.errors = Array.isArray(errors) ? errors : [];
            this.body = body === undefined ? null : body;
        }
    }

    /** layout 의 <meta> 에서 CSRF 헤더 이름과 토큰을 읽는다. 없으면 null. */
    function csrfHeader() {
        const token = document.querySelector('meta[name="_csrf"]')?.getAttribute('content');
        const header = document.querySelector('meta[name="_csrf_header"]')?.getAttribute('content');
        return token && header ? { [header]: token } : null;
    }

    /** { page: 0, keyword: '파마' } → '?page=0&keyword=%ED%8C%8C%EB%A7%88' (값이 null/undefined/'' 이면 제외) */
    function toQueryString(query) {
        if (!query) {
            return '';
        }
        const params = new URLSearchParams();
        Object.entries(query).forEach(([key, value]) => {
            if (value === null || value === undefined || value === '') {
                return;
            }
            (Array.isArray(value) ? value : [value]).forEach(item => params.append(key, String(item)));
        });
        const text = params.toString();
        return text ? '?' + text : '';
    }

    /** 응답 본문을 읽는다. 본문 없음(204 등) → null, JSON(problem+json, actuator 포함) → 객체, 그 외 → 문자열 */
    async function readBody(response) {
        if (response.status === 204 || response.status === 205) {
            return null;
        }
        const text = await response.text();
        if (!text) {
            return null;
        }
        const contentType = response.headers.get('Content-Type') || '';
        if (contentType.includes('json')) {
            try {
                return JSON.parse(text);
            } catch (ignored) {
                return text;
            }
        }
        return text;
    }

    /** 오류 응답을 ApiError 로 바꾼다. ProblemDetail 이면 그 내용을, 아니면 상태별 기본 문구를 쓴다. */
    function toApiError(response, body) {
        const status = response.status;
        const fallback = DEFAULT_PROBLEMS[status] || (status >= 500 ? DEFAULT_PROBLEMS[500] : DEFAULT_PROBLEMS[400]);
        const isProblem = body && typeof body === 'object' && (body.title || body.detail);
        return new ApiError({
            status,
            code: isProblem ? body.code : null,
            title: isProblem && body.title ? body.title : fallback.title,
            detail: isProblem && body.detail ? body.detail : fallback.detail,
            errors: isProblem ? body.errors : [],
            body
        });
    }

    /** 로그인이 필요할 때 로그인 화면으로 보낸다. (이미 로그인 화면이면 이동하지 않음 — 무한 이동 방지) */
    function redirectToLogin() {
        if (window.location.pathname !== '/login') {
            window.location.assign('/login');
        }
    }

    /**
     * API 를 호출한다. 성공하면 응답 본문(JSON 객체, 본문 없으면 null)을, 실패하면 ApiError 를 던진다.
     *
     * @param {string} method  HTTP 메서드
     * @param {string} url     같은 출처의 경로 (예: '/api/v1/products')
     * @param {object} [options]
     * @param {*}       [options.body]    요청 본문 — JSON 으로 보낸다
     * @param {object}  [options.query]   쿼리 파라미터 객체
     * @param {boolean} [options.silent]  true 면 오류 시 공통 알림을 띄우지 않는다 (화면에서 직접 처리할 때)
     * @param {number}  [options.timeout] 대기 시간(ms), 기본 15초
     * @param {string}  [options.accept]  Accept 헤더 (기본 application/json — 파일 받기는 download 가 바꾼다)
     * @param {boolean} [options.raw]     true 면 성공 응답을 읽지 않고 Response 그대로 돌려준다 (download 용)
     */
    async function request(method, url, options = {}) {
        const { body, query, silent = false, timeout = TIMEOUT_MS, accept = 'application/json', raw = false } = options;
        const headers = { Accept: accept };
        const init = { method, headers, credentials: 'same-origin' };

        if (body !== undefined) {
            headers['Content-Type'] = 'application/json';
            init.body = JSON.stringify(body);
        }
        if (method !== 'GET' && method !== 'HEAD') {
            Object.assign(headers, csrfHeader());
        }

        const controller = new AbortController();
        const timer = window.setTimeout(() => controller.abort(), timeout);
        init.signal = controller.signal;

        let response;
        try {
            response = await window.fetch(url + toQueryString(query), init);
        } catch (cause) {
            const timedOut = cause && cause.name === 'AbortError';
            const error = new ApiError({
                status: 0,
                code: timedOut ? 'TIMEOUT' : 'NETWORK_ERROR',
                title: timedOut ? '응답 지연' : '연결 실패',
                detail: timedOut
                    ? '서버 응답이 늦어 요청을 중단했습니다. 잠시 후 다시 시도해 주세요.'
                    : '서버에 연결할 수 없습니다. 프로그램이 실행 중인지 확인해 주세요.'
            });
            if (!silent) {
                window.notify?.error(error.detail, error.title);
            }
            throw error;
        } finally {
            window.clearTimeout(timer);
        }

        if (response.ok && raw) {
            return response;
        }
        const data = await readBody(response);
        if (response.ok) {
            return data;
        }

        const error = toApiError(response, data);
        if (response.status === 401) {
            redirectToLogin();
        } else if (error.code === 'PASSWORD_CHANGE_REQUIRED') {
            // 첫 로그인·초기화 후 비밀번호를 바꾸기 전 — 변경 화면으로 보낸다 (T01-06)
            window.location.assign('/my/password');
        } else if (!silent) {
            window.notify?.error(error.detail, error.title);
        }
        throw error;
    }

    /** 응답 헤더 Content-Disposition 에서 파일 이름 — RFC 5987 filename*=UTF-8''… 를 먼저, 없으면 filename="…" */
    function fileNameOf(disposition) {
        if (!disposition) {
            return null;
        }
        const encoded = /filename\*=UTF-8''([^;]+)/i.exec(disposition);
        if (encoded) {
            try {
                return decodeURIComponent(encoded[1].trim());
            } catch (ignored) {
                // 잘못된 인코딩이면 아래 일반 이름으로
            }
        }
        const plain = /filename="?([^";]+)"?/i.exec(disposition);
        return plain ? plain[1].trim() : null;
    }

    /**
     * 파일 받기 (T09-04 CSV 다운로드) — POST(CSRF 헤더 포함)로 요청하고, 받은 파일을 브라우저 다운로드로 저장한다.
     * 실패하면 request 와 같이 ApiError 를 던진다 (오류 본문은 ProblemDetail — Accept 에 problem+json 포함).
     *
     * @returns {Promise<{fileName: string, size: number, rowCount: number|null}>} 저장한 파일 이름·크기·줄 수(X-Row-Count)
     */
    async function download(url, body, options = {}) {
        const response = await request('POST', url, {
            timeout: 60000, ...options, body, raw: true, accept: 'text/csv, application/problem+json, application/json'
        });
        const blob = await response.blob();
        const fileName = fileNameOf(response.headers.get('Content-Disposition')) || 'download.csv';
        const rowHeader = response.headers.get('X-Row-Count');
        const href = window.URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = href;
        link.download = fileName;
        link.hidden = true;
        document.body.appendChild(link);
        link.click();
        link.remove();
        // 브라우저가 저장을 시작한 뒤 임시 주소를 풀어 메모리를 돌려준다
        window.setTimeout(() => window.URL.revokeObjectURL(href), 1000);
        return { fileName, size: blob.size, rowCount: rowHeader === null ? null : Number(rowHeader) };
    }

    window.api = Object.freeze({
        get: (url, options) => request('GET', url, options),
        post: (url, body, options) => request('POST', url, { ...options, body }),
        put: (url, body, options) => request('PUT', url, { ...options, body }),
        patch: (url, body, options) => request('PATCH', url, { ...options, body }),
        delete: (url, options) => request('DELETE', url, options),
        download,
        request,
        ApiError
    });
})(window, document);
