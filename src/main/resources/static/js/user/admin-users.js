/*
 * 사용자 관리 화면 스크립트 (관리자) — T02-03 (설계: docs/menus/M02-user.md, F-USER-01~05)
 *
 * - 목록: GET /api/v1/users (검색어·역할·상태·미접속, 페이지) → 표를 그린다
 * - 90일 미접속 경고: 같은 API 를 size=1 로 불러 건수만 확인
 * - 등록: POST /api/v1/users → 임시 비밀번호 대화상자(1회)
 * - 수정: PATCH /api/v1/users/{id} — 바뀐 항목만 보낸다. 잠금 해제는 {status: 'ACTIVE'}
 * - 비밀번호 초기화: PUT /api/v1/users/{id}/password → 임시 비밀번호 대화상자(1회)
 * - 본인 계정: 역할·상태 변경과 비밀번호 초기화 버튼을 막는다 (서버도 409 로 막음)
 *
 * 보안: 화면 문구는 모두 textContent / createElement 로 넣는다 (innerHTML 금지).
 *       임시 비밀번호는 대화상자를 닫으면 화면에서 지우고, 콘솔·저장소에 남기지 않는다.
 */
(function (window, document) {
    'use strict';

    const ROLE_LABEL = { ADMIN: '관리자', USER: '일반' };
    const STATUS_LABEL = { ACTIVE: '정상', LOCKED: '잠김', DISABLED: '비활성' };
    const STATUS_TAG = { ACTIVE: 'tag-success', LOCKED: 'tag-danger', DISABLED: 'tag-muted' };
    const LOGIN_ID_PATTERN = /^[a-z0-9]{4,20}$/;
    const INACTIVE_DAYS = 90;

    const $ = (id) => document.getElementById(id);

    /** 현재 검색 조건과 페이지 */
    const state = { page: 0, size: 20, keyword: '', role: '', status: '', inactiveDays: '' };
    /** 로그인한 관리자 본인 ID (본인 계정 보호용) */
    let myUserId = null;
    /** 수정 중인 사용자 */
    let editing = null;

    // ===== 공통 도구 =====

    /** ISO 일시 → "2026-12-01 09:10" (없으면 "-") */
    function formatDateTime(iso) {
        if (!iso) {
            return '-';
        }
        const d = new Date(iso);
        const pad = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
    }

    function el(tag, className, text) {
        const node = document.createElement(tag);
        if (className) {
            node.className = className;
        }
        if (text !== undefined && text !== null) {
            node.textContent = text;
        }
        return node;
    }

    function button(text, className, onClick) {
        const b = el('button', 'btn btn-sm ' + className, text);
        b.type = 'button';
        b.addEventListener('click', onClick);
        return b;
    }

    /** 대화상자 안 오류 상자에 서버 문구와 항목별 사유를 보여 준다 */
    function showError(box, error) {
        box.replaceChildren(el('p', 'form-error-text', error.detail || '처리하지 못했습니다. 잠시 후 다시 시도해 주세요.'));
        const reasons = (error.errors || []).map((e) => el('li', null, e.reason));
        if (reasons.length) {
            const list = el('ul', 'form-error-list');
            list.replaceChildren(...reasons);
            box.appendChild(list);
        }
        box.hidden = false;
    }

    function clearError(box) {
        box.replaceChildren();
        box.hidden = true;
    }

    // ===== 목록 =====

    async function load() {
        const tbody = $('user-rows');
        try {
            const page = await window.api.get('/api/v1/users', {
                query: {
                    keyword: state.keyword, role: state.role, status: state.status,
                    inactiveDays: state.inactiveDays, page: state.page, size: state.size
                }
            });
            // 마지막 페이지의 항목을 모두 비활성화하는 등으로 현재 페이지가 비면 앞 페이지로
            if (page.content.length === 0 && state.page > 0 && page.totalPages > 0) {
                state.page = page.totalPages - 1;
                return load();
            }
            renderRows(page);
            renderPagination(page);
        } catch (e) {
            tbody.replaceChildren(emptyRow('목록을 불러오지 못했습니다.'));
        }
    }

    function emptyRow(message) {
        const tr = el('tr');
        const td = el('td', 'table-empty', message);
        td.colSpan = 7;
        tr.appendChild(td);
        return tr;
    }

    function renderRows(page) {
        const tbody = $('user-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow('조건에 맞는 사용자가 없습니다.'));
            return;
        }
        tbody.replaceChildren(...page.content.map((user, index) => {
            const tr = el('tr');
            tr.appendChild(el('td', 'col-no', String(page.page * page.size + index + 1)));
            tr.appendChild(el('td', null, user.loginId));

            const nameCell = el('td', null, user.userName);
            if (user.mustChangePassword) {
                nameCell.appendChild(el('span', 'tag tag-warning', '임시 비밀번호'));
            }
            if (user.userId === myUserId) {
                nameCell.appendChild(el('span', 'tag tag-info', '나'));
            }
            tr.appendChild(nameCell);

            tr.appendChild(el('td', null, ROLE_LABEL[user.role] || user.role));
            const statusCell = el('td');
            statusCell.appendChild(el('span', 'tag ' + (STATUS_TAG[user.status] || ''), STATUS_LABEL[user.status] || user.status));
            tr.appendChild(statusCell);
            tr.appendChild(el('td', null, formatDateTime(user.lastLoginAt)));

            const actions = el('td', 'col-actions');
            actions.appendChild(button('수정', 'btn-secondary', () => openEdit(user)));
            if (user.status === 'LOCKED') {
                actions.appendChild(button('잠금 해제', 'btn-secondary', () => unlock(user)));
            }
            if (user.userId !== myUserId) {
                actions.appendChild(button('비번 초기화', 'btn-ghost', () => resetPassword(user)));
            }
            tr.appendChild(actions);
            return tr;
        }));
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('user-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}명`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    /** 90일 이상 접속하지 않은 정상 계정 건수 → 경고 (ISMS A-12) */
    async function loadInactiveWarning() {
        try {
            const page = await window.api.get('/api/v1/users', {
                query: { inactiveDays: INACTIVE_DAYS, status: 'ACTIVE', size: 1 }, silent: true
            });
            const box = $('inactive-warning');
            box.hidden = page.totalElements === 0;
            $('inactive-warning-text').textContent =
                `⚠ ${INACTIVE_DAYS}일 이상 접속하지 않은 계정 ${page.totalElements}건 — 비활성화를 검토하세요.`;
        } catch (e) {
            // 경고만 못 보여 줄 뿐 화면 사용에는 지장 없음
        }
    }

    function applySearchForm() {
        state.keyword = $('search-keyword').value.trim();
        state.role = $('search-role').value;
        state.status = $('search-status').value;
        state.inactiveDays = $('search-inactive').value;
        state.page = 0;
    }

    // ===== 등록 =====

    function openCreate() {
        $('user-create-form').reset();
        clearError($('create-error'));
        $('create-submit').disabled = false;
        $('user-create-dialog').showModal();
        $('create-loginId').focus();
    }

    async function submitCreate(event) {
        event.preventDefault();
        const box = $('create-error');
        clearError(box);
        const loginId = $('create-loginId').value.trim();
        const userName = $('create-userName').value.trim();
        if (!LOGIN_ID_PATTERN.test(loginId)) {
            showError(box, { detail: '아이디는 영문 소문자와 숫자 4~20자로 입력해 주세요.' });
            $('create-loginId').focus();
            return;
        }
        if (!userName) {
            showError(box, { detail: '이름을 입력해 주세요.' });
            $('create-userName').focus();
            return;
        }

        $('create-submit').disabled = true;
        try {
            const created = await window.api.post('/api/v1/users',
                { loginId, userName, role: $('create-role').value }, { silent: true });
            $('user-create-dialog').close();
            showTemporaryPassword(`${created.loginId} (${userName}) 계정을 등록했습니다.`, created.temporaryPassword);
            state.page = 0;
            load();
            loadInactiveWarning();
        } catch (e) {
            showError(box, e);
            $('create-submit').disabled = false;
        }
    }

    // ===== 수정 =====

    function openEdit(user) {
        editing = user;
        const self = user.userId === myUserId;
        $('edit-loginId').textContent = user.loginId;
        $('edit-userName').value = user.userName;
        $('edit-role').value = user.role;

        // 잠긴 계정은 "잠김(그대로)" 선택지를 맨 앞에 두고, 정상을 고르면 잠금 해제
        const status = $('edit-status');
        status.querySelector('option[data-locked]')?.remove();
        if (user.status === 'LOCKED') {
            const locked = el('option', null, '잠김 (그대로 두기 — 정상을 고르면 잠금 해제)');
            locked.value = 'LOCKED';
            locked.dataset.locked = 'true';
            status.prepend(locked);
        }
        status.value = user.status;

        $('edit-role').disabled = self;
        status.disabled = self;
        $('edit-self-note').hidden = !self;
        clearError($('edit-error'));
        $('edit-submit').disabled = false;
        $('user-edit-dialog').showModal();
        $('edit-userName').focus();
    }

    async function submitEdit(event) {
        event.preventDefault();
        const box = $('edit-error');
        clearError(box);
        const userName = $('edit-userName').value.trim();
        if (!userName) {
            showError(box, { detail: '이름을 입력해 주세요.' });
            return;
        }
        // 바뀐 항목만 보낸다 (PATCH)
        const body = {};
        if (userName !== editing.userName) {
            body.userName = userName;
        }
        if ($('edit-role').value !== editing.role) {
            body.role = $('edit-role').value;
        }
        const status = $('edit-status').value;
        if (status !== editing.status && status !== 'LOCKED') {
            body.status = status;
        }
        if (Object.keys(body).length === 0) {
            $('user-edit-dialog').close();
            window.notify?.info('바뀐 내용이 없습니다.');
            return;
        }

        $('edit-submit').disabled = true;
        try {
            await window.api.patch(`/api/v1/users/${encodeURIComponent(editing.userId)}`, body, { silent: true });
            $('user-edit-dialog').close();
            window.notify?.success(body.role || body.status
                ? '저장했습니다. 해당 사용자는 다시 로그인해야 합니다.' : '저장했습니다.');
            load();
            loadInactiveWarning();
        } catch (e) {
            showError(box, e);
            $('edit-submit').disabled = false;
        }
    }

    // ===== 잠금 해제 · 비밀번호 초기화 =====

    async function unlock(user) {
        if (!window.confirm(`${user.loginId} (${user.userName}) 계정의 잠금을 해제할까요?`)) {
            return;
        }
        try {
            await window.api.patch(`/api/v1/users/${encodeURIComponent(user.userId)}`, { status: 'ACTIVE' });
            window.notify?.success('잠금을 해제했습니다. 바로 로그인할 수 있습니다.');
            load();
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다
        }
    }

    async function resetPassword(user) {
        if (!window.confirm(`${user.loginId} (${user.userName}) 계정의 비밀번호를 초기화할까요?\n`
            + '그 사용자의 로그인은 모두 종료되고, 임시 비밀번호로 다시 로그인해야 합니다.')) {
            return;
        }
        try {
            const result = await window.api.put(`/api/v1/users/${encodeURIComponent(user.userId)}/password`);
            showTemporaryPassword(`${user.loginId} (${user.userName}) 계정의 비밀번호를 초기화했습니다.`,
                result.temporaryPassword);
            load();
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다
        }
    }

    // ===== 임시 비밀번호 (1회 표시) =====

    function showTemporaryPassword(message, password) {
        $('temp-password-target').textContent = message;
        $('temp-password-value').textContent = password;
        $('temp-password-dialog').showModal();
    }

    async function copyTemporaryPassword() {
        const value = $('temp-password-value').textContent;
        try {
            await navigator.clipboard.writeText(value);
            window.notify?.success('임시 비밀번호를 복사했습니다.');
        } catch (e) {
            // 클립보드를 쓸 수 없으면 글자를 선택해 직접 복사하게 한다
            const range = document.createRange();
            range.selectNodeContents($('temp-password-value'));
            const selection = window.getSelection();
            selection.removeAllRanges();
            selection.addRange(range);
            window.notify?.info('비밀번호를 선택했습니다. Ctrl+C(⌘+C)로 복사해 주세요.');
        }
    }

    // ===== 이벤트 연결 =====

    $('user-search').addEventListener('submit', (event) => {
        event.preventDefault();
        applySearchForm();
        load();
    });
    $('search-reset').addEventListener('click', () => {
        $('user-search').reset();
        applySearchForm();
        load();
    });
    $('inactive-filter').addEventListener('click', () => {
        $('search-inactive').value = String(INACTIVE_DAYS);
        $('search-status').value = 'ACTIVE';
        applySearchForm();
        load();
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

    $('user-create-open').addEventListener('click', openCreate);
    $('user-create-form').addEventListener('submit', submitCreate);
    $('user-edit-form').addEventListener('submit', submitEdit);
    $('temp-password-copy').addEventListener('click', copyTemporaryPassword);
    // 임시 비밀번호는 대화상자를 닫으면(확인·Esc 모두) 화면에서 지운다
    $('temp-password-dialog').addEventListener('close', () => {
        $('temp-password-value').textContent = '';
        $('temp-password-target').textContent = '';
    });
    document.querySelectorAll('[data-dialog-close]').forEach((b) =>
        b.addEventListener('click', () => b.closest('dialog').close()));

    // ===== 시작 =====

    (async function init() {
        try {
            const me = await window.api.get('/api/v1/users/me', { silent: true });
            myUserId = me.userId;
        } catch (e) {
            // 본인 표시만 못 할 뿐 — 본인 계정 보호는 서버가 한다 (409)
        }
        load();
        loadInactiveWarning();
    })();
})(window, document);
