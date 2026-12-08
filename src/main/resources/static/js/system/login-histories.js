/*
 * 접속기록 화면 스크립트 (관리자 전용) — T08-02b (설계: docs/menus/M09-system.md 1.3, F-SYS-03 · ISMS L-5)
 *
 * - 목록: GET /api/v1/login-histories (기간·아이디·이벤트·IP, 페이지) — 최신순 고정, 수정·삭제 동작 없음
 * - 반복 실패: GET /api/v1/login-histories/repeated-failures (같은 기간) — 실패가 잠금 기준 이상인 아이디
 * - 토큰 재사용 경고: 같은 기간 TOKEN_REUSE 목록의 건수(size=1 의 totalElements)가 1 이상이면 위쪽에 경고
 * - 기간 기본값: 최근 30일 (오늘 포함, 브라우저 날짜 — 서버는 한국 날짜로 해석). 최대 3개월은 서버가 400
 * - 없는 아이디 시도의 아이디는 서버가 가려서 보낸다 → 그 아이디로는 거르지 않는다(링크 없음)
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지).
 */
(function (window, document) {
    'use strict';

    const { el, formatNumber, emptyRow } = window.ui;
    const $ = (id) => document.getElementById(id);

    const EVENT_LABEL = {
        LOGIN_SUCCESS: '로그인 성공', LOGIN_FAIL: '로그인 실패', ACCOUNT_LOCKED: '계정 잠금', LOGOUT: '로그아웃', TOKEN_REUSE: '토큰 재사용'
    };
    /** 이벤트 칸 태그 색 — 색만으로 구분하지 않도록 글자(이벤트 이름)와 함께 */
    const EVENT_TAG = {
        LOGIN_SUCCESS: 'tag-success', LOGIN_FAIL: 'tag-warning', ACCOUNT_LOCKED: 'tag-danger', LOGOUT: 'tag-info', TOKEN_REUSE: 'tag-danger'
    };
    /** 줄 강조 — 잠금·토큰 재사용은 진하게, 실패는 옅게 */
    const ROW_CLASS = { ACCOUNT_LOCKED: 'is-alert', TOKEN_REUSE: 'is-alert', LOGIN_FAIL: 'is-warn' };
    const REASON_LABEL = { BAD_CREDENTIALS: '아이디·비밀번호 틀림', LOCKED: '잠긴 계정', DISABLED: '비활성 계정', RATE_LIMITED: '요청 과다' };
    const AGENT_MAX = 60;
    const COLUMN_COUNT = 6;
    const REPEATED_COLUMNS = 6;
    const DEFAULT_DAYS = 30;

    const state = { page: 0, size: 20, from: '', to: '', loginId: '', eventType: '', clientIp: '' };

    // ===== 조회 =====

    /** 목록 + (기간이 바뀌었을 수 있으니) 반복 실패·토큰 재사용 경고를 함께 */
    function loadAll() {
        load();
        loadRepeated();
        loadTokenReuse();
    }

    async function load() {
        try {
            const page = await window.api.get('/api/v1/login-histories', {
                query: {
                    from: state.from, to: state.to, loginId: state.loginId, eventType: state.eventType,
                    clientIp: state.clientIp, page: state.page, size: state.size
                }
            });
            renderRows(page);
            renderPagination(page);
        } catch (e) {
            // 기간 3개월 초과 등 서버 오류 문구는 api.js 가 공통 알림으로 보여 준다
            $('login-rows').replaceChildren(emptyRow('접속 기록을 불러오지 못했습니다.', COLUMN_COUNT));
        }
    }

    async function loadRepeated() {
        $('repeated-period').textContent = state.from && state.to ? `${state.from} ~ ${state.to}` : '';
        try {
            // 목록과 같은 오류 알림이 두 번 뜨지 않게 silent
            const rows = await window.api.get('/api/v1/login-histories/repeated-failures',
                { query: { from: state.from, to: state.to }, silent: true });
            const tbody = $('repeated-rows');
            if (rows.length === 0) {
                tbody.replaceChildren(emptyRow('잠금 기준 이상 실패한 계정이 없습니다.', REPEATED_COLUMNS));
                return;
            }
            tbody.replaceChildren(...rows.map(repeatedRow));
        } catch (e) {
            $('repeated-rows').replaceChildren(emptyRow('반복 실패 계정을 불러오지 못했습니다.', REPEATED_COLUMNS));
        }
    }

    async function loadTokenReuse() {
        try {
            const page = await window.api.get('/api/v1/login-histories', {
                query: { from: state.from, to: state.to, eventType: 'TOKEN_REUSE', page: 0, size: 1 }, silent: true
            });
            const count = page.totalElements;
            $('token-reuse-warning').hidden = count === 0;
            $('token-reuse-text').textContent =
                `조회 기간에 토큰 재사용이 ${formatNumber(count)}건 있습니다 — 로그인 정보 탈취가 의심됩니다. 해당 계정의 비밀번호를 초기화해 주세요.`;
        } catch (e) {
            $('token-reuse-warning').hidden = true;
        }
    }

    // ===== 그리기 =====

    function repeatedRow(r) {
        const tr = el('tr', r.locked ? 'login-row is-alert' : 'login-row is-warn');
        const idCell = el('td');
        if (r.registered) {
            // 등록된 계정만 원문 — 누르면 그 아이디의 기록만
            const link = el('button', 'login-id-link', r.loginId);
            link.type = 'button';
            link.addEventListener('click', () => filterByLoginId(r.loginId));
            idCell.appendChild(link);
        } else {
            idCell.appendChild(document.createTextNode(r.loginId));
            idCell.appendChild(el('span', 'tag tag-warning', '없는 아이디'));
        }
        tr.appendChild(idCell);
        tr.appendChild(el('td', 'col-num', formatNumber(r.failCount)));
        tr.appendChild(el('td', 'col-num', formatNumber(r.ipCount)));
        tr.appendChild(el('td', 'col-muted', formatDateTime(r.firstFailedAt)));
        tr.appendChild(el('td', 'col-muted', formatDateTime(r.lastFailedAt)));
        tr.appendChild(el('td', null, r.locked ? '잠김' : '-'));
        return tr;
    }

    function renderRows(page) {
        const tbody = $('login-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow('조건에 맞는 접속 기록이 없습니다.', COLUMN_COUNT));
            return;
        }
        tbody.replaceChildren(...page.content.map(loginRow));
    }

    function loginRow(h) {
        const tr = el('tr', 'login-row' + (ROW_CLASS[h.eventType] ? ' ' + ROW_CLASS[h.eventType] : ''));
        tr.appendChild(el('td', 'col-muted', formatDateTime(h.createdAt)));

        const idCell = el('td');
        idCell.appendChild(document.createTextNode(h.loginId));
        if (h.registered) {
            if (h.userName) {
                idCell.appendChild(el('span', 'login-user-name', h.userName));
            }
        } else {
            idCell.appendChild(el('span', 'tag tag-warning', '없는 아이디'));
        }
        tr.appendChild(idCell);

        const eventCell = el('td');
        eventCell.appendChild(el('span', 'tag ' + (EVENT_TAG[h.eventType] || ''), EVENT_LABEL[h.eventType] || h.eventType));
        tr.appendChild(eventCell);
        tr.appendChild(el('td', null, h.failReason ? (REASON_LABEL[h.failReason] || h.failReason) : '-'));
        tr.appendChild(el('td', 'col-muted', h.clientIp || '-'));

        const agent = el('td', 'login-agent', shortAgent(h.userAgent));
        if (h.userAgent) {
            agent.title = h.userAgent; // 전체는 마우스를 올리면
        }
        tr.appendChild(agent);
        return tr;
    }

    function shortAgent(value) {
        if (!value) {
            return '-';
        }
        return value.length > AGENT_MAX ? value.slice(0, AGENT_MAX) + '…' : value;
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('login-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}건`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    // ===== 날짜 =====

    function toDateValue(d) {
        const pad = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
    }

    /** 기간 기본값: 오늘 포함 최근 30일 */
    function setDefaultPeriod() {
        const today = new Date();
        const start = new Date(today.getFullYear(), today.getMonth(), today.getDate() - (DEFAULT_DAYS - 1));
        $('search-from').value = toDateValue(start);
        $('search-to').value = toDateValue(today);
    }

    function formatDateTime(value) {
        if (!value) {
            return '-';
        }
        const d = new Date(value);
        if (Number.isNaN(d.getTime())) {
            return value;
        }
        const pad = (n) => String(n).padStart(2, '0');
        return `${toDateValue(d)} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
    }

    // ===== 검색 =====

    /** 검색 칸 → 조건. 날짜는 둘 다 넣거나 둘 다 비워야 한다 (서버 규칙과 같음) */
    function applySearchForm() {
        const from = $('search-from').value;
        const to = $('search-to').value;
        if (Boolean(from) !== Boolean(to)) {
            window.notify?.error('시작일과 종료일을 함께 입력해 주세요.', '입력값 오류');
            return false;
        }
        if (from && to && from > to) {
            window.notify?.error('시작일은 종료일보다 늦을 수 없습니다.', '입력값 오류');
            return false;
        }
        state.from = from;
        state.to = to;
        state.loginId = $('search-login-id').value.trim();
        state.eventType = $('search-event').value;
        state.clientIp = $('search-ip').value.trim();
        state.page = 0;
        return true;
    }

    function filterByLoginId(loginId) {
        $('search-login-id').value = loginId;
        $('search-event').value = '';
        if (applySearchForm()) {
            load();
        }
    }

    // ===== 이벤트 연결 =====

    $('login-search').addEventListener('submit', (event) => {
        event.preventDefault();
        if (applySearchForm()) {
            loadAll();
        }
    });
    $('search-reset').addEventListener('click', () => {
        $('login-search').reset();
        setDefaultPeriod();
        applySearchForm();
        loadAll();
    });
    $('token-reuse-filter').addEventListener('click', () => {
        $('search-event').value = 'TOKEN_REUSE';
        if (applySearchForm()) {
            load();
        }
    });
    $('page-prev').addEventListener('click', () => {
        if (state.page > 0) {
            state.page -= 1;
            load();
        }
    });
    $('page-next').addEventListener('click', () => {
        state.page += 1;
        load();
    });

    // ===== 시작 =====

    setDefaultPeriod();
    applySearchForm();
    loadAll();
})(window, document);
