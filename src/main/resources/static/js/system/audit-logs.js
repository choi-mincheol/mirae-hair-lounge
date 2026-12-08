/*
 * 감사 로그 화면 스크립트 (관리자 전용) — T08-02 (설계: docs/menus/M09-system.md 1.2, F-SYS-02)
 *
 * - 목록: GET /api/v1/audit-logs (기간·사용자 아이디·행위·대상 종류, 페이지) — 최신순 고정, 수정·삭제 동작 없음
 * - 기간 기본값: 최근 7일 (오늘 포함, 브라우저 날짜 — 서버는 한국 날짜로 해석). 최대 3개월은 서버가 400 으로 막는다
 * - [상세]: 대화상자에 대상(식별 정보)·바뀐 항목(전→후)·그 밖의 값을 보여 준다
 *   상세 JSON 모양: {"target":{…}, "changes":{"항목":{"before","after"} | {"changed":true}}, 그 밖의 값…} (T08-01 AuditChanges)
 * - 항목 이름·값은 아래 표로 한글로 바꾸고, 표에 없는 이름은 그대로 보여 준다 (새 기록 종류가 생겨도 깨지지 않게)
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지). 개인정보는 기록할 때 이미 가려져 있다.
 */
(function (window, document) {
    'use strict';

    const { el, button, formatNumber, emptyRow, bindDialogClose } = window.ui;
    const $ = (id) => document.getElementById(id);

    const ACTION_LABEL = {
        CREATE: '등록', UPDATE: '수정', DELETE: '삭제', CONFIRM: '확정', CANCEL: '취소', ADJUST: '재고 조정',
        UNLOCK: '잠금 해제', RESET_PASSWORD: '비밀번호 초기화', CHANGE_ROLE: '역할 변경', CHANGE_PASSWORD: '비밀번호 변경(본인)',
        VIEW_PERSONAL_INFO: '개인정보 원문 조회', DOWNLOAD: '다운로드', PURGE_LOG: '로그 정리'
    };
    const TARGET_LABEL = {
        USER: '사용자', CUSTOMER: '거래처', SALES_ORDER: '판매', PRODUCT_CATEGORY: '카테고리', PRODUCT: '상품',
        PRODUCT_SKU: '옵션', INVENTORY: '재고', AUDIT_LOG: '감사 로그', LOGIN_HISTORY: '접속기록'
    };
    /** 상세 항목 이름 → 한글 */
    const FIELD_LABEL = {
        loginId: '아이디', userName: '이름', role: '역할', status: '상태', orderNo: '판매번호', customerCode: '거래처 코드',
        salonName: '상호', orderDate: '판매일', totalAmount: '합계', items: '품목', memo: '메모', itemCount: '품목 수',
        priceOverrides: '단가 직접 변경', cancelReason: '취소 사유', fields: '열람 항목', purpose: '목적'
    };
    /** 상세 값(코드) → 한글 */
    const VALUE_LABEL = {
        USER: '일반', ADMIN: '관리자', ACTIVE: '정상', LOCKED: '잠김', DISABLED: '비활성',
        DRAFT: '임시 저장', CONFIRMED: '확정', CANCELED: '취소',
        ownerPhone: '대표자 휴대폰', ownerName: '대표자명'
    };
    /** 목록의 "대상" 칸에 먼저 보여 줄 식별 정보 (앞에서부터 있는 것) */
    const TARGET_KEYS = ['orderNo', 'loginId', 'customerCode'];
    const COLUMN_COUNT = 7;
    const DEFAULT_DAYS = 7;

    const state = { page: 0, size: 20, from: '', to: '', loginId: '', action: '', targetType: '' };

    // ===== 목록 =====

    async function load() {
        try {
            const page = await window.api.get('/api/v1/audit-logs', {
                query: {
                    from: state.from, to: state.to, loginId: state.loginId, action: state.action,
                    targetType: state.targetType, page: state.page, size: state.size
                }
            });
            renderRows(page);
            renderPagination(page);
        } catch (e) {
            // 기간 3개월 초과 등 서버 오류 문구는 api.js 가 공통 알림으로 보여 준다
            $('audit-rows').replaceChildren(emptyRow('감사 로그를 불러오지 못했습니다.', COLUMN_COUNT));
        }
    }

    function renderRows(page) {
        const tbody = $('audit-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow('조건에 맞는 감사 로그가 없습니다.', COLUMN_COUNT));
            return;
        }
        tbody.replaceChildren(...page.content.map(auditRow));
    }

    function auditRow(log) {
        const tr = el('tr');
        tr.appendChild(el('td', 'col-muted', formatDateTime(log.createdAt)));

        const userCell = el('td');
        userCell.appendChild(document.createTextNode(log.loginId || '(시스템)'));
        if (log.userName) {
            userCell.appendChild(el('span', 'audit-user-name', log.userName));
        }
        tr.appendChild(userCell);

        tr.appendChild(el('td', null, ACTION_LABEL[log.action] || log.action));
        tr.appendChild(el('td', null, targetText(log)));
        tr.appendChild(el('td', 'audit-summary', summary(log.detail)));
        tr.appendChild(el('td', 'col-muted', log.clientIp || '-'));

        const actionCell = el('td');
        actionCell.appendChild(button('상세', 'btn-secondary', () => openDetail(log)));
        tr.appendChild(actionCell);
        return tr;
    }

    /** 대상 칸: "판매 SO-…" / "사용자 staff01" / "거래처 C-0001 헤어살롱" / 없으면 "#ID" */
    function targetText(log) {
        const type = TARGET_LABEL[log.targetType] || log.targetType;
        const target = (log.detail && log.detail.target) || {};
        const key = TARGET_KEYS.find((k) => target[k]);
        if (key) {
            return `${type} ${target[key]}${key === 'customerCode' && target.salonName ? ' ' + target.salonName : ''}`;
        }
        return log.targetId != null ? `${type} #${log.targetId}` : type;
    }

    /** 내용 칸: 바뀐 항목 "역할 일반→관리자 · 메모 변경" / 열람 항목 / 취소 사유 */
    function summary(detail) {
        if (!detail) {
            return '-';
        }
        const parts = Object.entries(detail.changes || {}).map(([field, change]) => {
            const label = FIELD_LABEL[field] || field;
            if (change && change.changed === true) {
                return `${label} 변경`;
            }
            if (Array.isArray(change.before) || Array.isArray(change.after)) {
                return `${label} 변경`;
            }
            return `${label} ${shortValue(change.before)}→${shortValue(change.after)}`;
        });
        if (detail.fields) {
            parts.push('열람: ' + formatValue('fields', detail.fields));
        }
        if (detail.cancelReason) {
            parts.push('사유: ' + detail.cancelReason);
        }
        return parts.length ? parts.join(' · ') : '-';
    }

    function shortValue(value) {
        return value == null || value === '' ? '없음' : formatValue(null, value);
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('audit-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}건`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    // ===== 상세 =====

    function openDetail(log) {
        const detail = log.detail || {};
        fillMeta($('audit-detail-meta'), [
            ['일시', formatDateTime(log.createdAt)],
            ['사용자', (log.loginId || '(시스템)') + (log.userName ? ` (${log.userName})` : '')],
            ['행위', ACTION_LABEL[log.action] || log.action],
            ['대상', (TARGET_LABEL[log.targetType] || log.targetType) + (log.targetId != null ? ` #${log.targetId}` : '')],
            ['IP', log.clientIp || '-']
        ]);

        const target = Object.entries(detail.target || {});
        fillMeta($('audit-detail-target'), target.map(([k, v]) => [FIELD_LABEL[k] || k, formatValue(k, v)]));
        $('audit-detail-target-section').hidden = target.length === 0;

        const changes = Object.entries(detail.changes || {});
        $('audit-detail-changes').replaceChildren(...changes.map(([field, change]) => changeRow(field, change)));
        $('audit-detail-changes-section').hidden = changes.length === 0;

        const values = Object.entries(detail).filter(([k]) => k !== 'target' && k !== 'changes');
        fillMeta($('audit-detail-values'), values.map(([k, v]) => [FIELD_LABEL[k] || k, formatValue(k, v)]));
        $('audit-detail-values-section').hidden = values.length === 0;

        $('audit-detail-empty').hidden = target.length + changes.length + values.length > 0;
        $('audit-detail-dialog').showModal();
    }

    function changeRow(field, change) {
        const tr = el('tr');
        tr.appendChild(el('td', null, FIELD_LABEL[field] || field));
        if (change && change.changed === true) {
            // 자유 입력(메모 등)은 값 없이 바뀌었다는 사실만 기록한다 (개인정보가 섞일 수 있음 — T08-01)
            const td = el('td', 'col-muted', '바뀜 (내용은 기록하지 않음)');
            td.colSpan = 2;
            tr.appendChild(td);
            return tr;
        }
        tr.appendChild(el('td', 'col-muted', formatValue(field, change.before)));
        tr.appendChild(el('td', 'audit-after', formatValue(field, change.after)));
        return tr;
    }

    function fillMeta(dl, pairs) {
        dl.replaceChildren(...pairs.flatMap(([term, value]) => [el('dt', null, term), el('dd', null, value)]));
    }

    /** 값 표시: 금액·숫자는 천 단위, 코드 값은 한글, 목록은 줄마다, 단가 변경은 "옵션 기준가 → 단가" */
    function formatValue(field, value) {
        if (value == null || value === '') {
            return '-';
        }
        if (Array.isArray(value)) {
            return value.map((v) => (v && typeof v === 'object') ? overrideText(v) : formatValue(field, v)).join(', ');
        }
        if (typeof value === 'number') {
            return formatNumber(value);
        }
        if (typeof value === 'object') {
            return Object.entries(value).map(([k, v]) => `${FIELD_LABEL[k] || k}: ${formatValue(k, v)}`).join(', ');
        }
        return VALUE_LABEL[value] || String(value);
    }

    function overrideText(v) {
        if ('skuCode' in v) {
            return `${v.skuCode} 기준가 ${formatNumber(v.basePrice)} → ${formatNumber(v.unitPrice)}`;
        }
        return formatValue(null, v);
    }

    // ===== 날짜 =====

    function toDateValue(d) {
        const pad = (n) => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
    }

    /** 기간 기본값: 오늘 포함 최근 7일 */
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
        state.action = $('search-action').value;
        state.targetType = $('search-target-type').value;
        state.page = 0;
        return true;
    }

    // ===== 이벤트 연결 =====

    $('audit-search').addEventListener('submit', (event) => {
        event.preventDefault();
        if (applySearchForm()) {
            load();
        }
    });
    $('search-reset').addEventListener('click', () => {
        $('audit-search').reset();
        setDefaultPeriod();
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
    bindDialogClose();

    // ===== 시작 =====

    setDefaultPeriod();
    applySearchForm();
    load();
})(window, document);
