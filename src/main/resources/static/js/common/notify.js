/*
 * 공통 알림(토스트) — T00-06
 *
 * 화면 오른쪽 아래에 잠깐 떴다 사라지는 안내 상자를 띄운다.
 *   notify.success('저장했습니다.');
 *   notify.error('이미 등록된 상품코드입니다.', '상품코드 중복');
 *   notify.info('검색 결과가 없습니다.');
 *
 * 보안 (ISMS W-2 XSS 방지)
 * - 문구는 반드시 textContent 로 넣는다. innerHTML 을 쓰면 서버·사용자 입력에 섞인 <script> 등이 실행될 수 있다.
 *   (TemplateSecurityRulesTest 가 static/js 에서 innerHTML 사용을 검사)
 *
 * 접근성
 * - 오류는 role="alert"(즉시 읽어 줌), 그 외는 role="status"(차례가 되면 읽어 줌)로 화면 낭독기에 알린다.
 */
(function (window, document) {
    'use strict';

    /** 종류별 표시 시간(ms) — 오류는 읽을 시간이 더 필요하므로 길게 */
    const DURATION = { success: 3000, info: 4000, error: 7000 };
    /** 동시에 쌓이는 최대 개수 — 넘으면 가장 오래된 것부터 닫는다 */
    const MAX_TOASTS = 3;

    /** 알림 영역(없으면 만든다). 레이아웃마다 따로 넣지 않아도 되게 자동 생성한다. */
    function region() {
        let element = document.getElementById('toast-region');
        if (!element) {
            element = document.createElement('div');
            element.id = 'toast-region';
            element.className = 'toast-region';
            document.body.appendChild(element);
        }
        return element;
    }

    /**
     * 알림을 띄운다.
     * @param {'success'|'info'|'error'} type 종류
     * @param {string} message 본문
     * @param {string} [title] 제목 (생략 시 종류별 기본 제목)
     */
    function show(type, message, title) {
        const container = region();
        while (container.children.length >= MAX_TOASTS) {
            container.firstElementChild.remove();
        }

        const toast = document.createElement('div');
        toast.className = 'toast toast-' + type;
        toast.setAttribute('role', type === 'error' ? 'alert' : 'status');

        const heading = document.createElement('strong');
        heading.className = 'toast-title';
        heading.textContent = title || { success: '완료', info: '안내', error: '오류' }[type];

        const body = document.createElement('p');
        body.className = 'toast-message';
        body.textContent = message || '';

        const close = document.createElement('button');
        close.type = 'button';
        close.className = 'toast-close';
        close.setAttribute('aria-label', '알림 닫기');
        close.textContent = '×';
        close.addEventListener('click', () => toast.remove());

        toast.append(heading, close, body);
        container.appendChild(toast);

        window.setTimeout(() => toast.remove(), DURATION[type] || DURATION.info);
        return toast;
    }

    window.notify = Object.freeze({
        success: (message, title) => show('success', message, title),
        info: (message, title) => show('info', message, title),
        error: (message, title) => show('error', message, title)
    });
})(window, document);
