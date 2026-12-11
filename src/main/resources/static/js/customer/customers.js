/*
 * 거래처(미용실) 관리 화면 스크립트 — T04-03 (설계: docs/menus/M04-customer.md 1·4장)
 *
 * - 목록: GET /api/v1/customers (검색어·지역·상태, 페이지) — 대표자명·휴대폰은 서버가 마스킹해 보낸다
 * - 상세: GET /api/v1/customers/{id} (휴대폰 마스킹) → [보기] 를 누르면 ?unmask=true 로 원문 (서버가 조회를 기록)
 * - 등록: POST /api/v1/customers (코드 자동 채번)
 * - 수정: PUT /api/v1/customers/{id} — 전체 수정이라 대화상자를 원문으로 채운다
 *         (휴대폰이 있으면 ?unmask=true 로 불러오며, 이 조회도 기록된다)
 * - 비활성/거래 재개: PATCH /api/v1/customers/{id}, 삭제: DELETE — 관리자에게만 버튼을 그린다
 * - [CSV 다운로드] (T09-04b): 지금 조회된 조건(state)으로 POST /api/v1/customer-exports — 사유 대화상자는 common/download.js.
 *   대표자명·휴대폰은 서버가 마스킹, 주소·메모는 넣지 않는다
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지). 실제 권한 통제는 서버가 한다.
 */
(function (window, document) {
    'use strict';

    const { el, button, showError, clearError, emptyRow, bindDialogClose } = window.ui;
    const $ = (id) => document.getElementById(id);

    const STATUS_LABEL = { ACTIVE: '거래중', INACTIVE: '비활성' };
    const COLUMN_COUNT = 8;

    /** 관리자 화면인가 — 표시 요소는 관리자에게만 그려진다 (실제 권한은 서버가 검사) */
    const isAdmin = !!$('customer-admin-mode');

    /** 검색 조건·페이지 (상태 기본값: 거래중) */
    const state = { page: 0, size: 20, keyword: '', region: '', status: 'ACTIVE' };
    /** 등록/수정 대화상자 대상 */
    let formDialog = { mode: 'create', customer: null };
    /** 상세 대화상자에 보이는 거래처 */
    let detailCustomer = null;

    // ===== 목록 =====

    async function load() {
        try {
            const page = await window.api.get('/api/v1/customers', {
                query: { keyword: state.keyword, region: state.region, status: state.status, page: state.page, size: state.size }
            });
            // 마지막 페이지의 거래처를 삭제·비활성해 현재 페이지가 비면 앞 페이지로
            if (page.content.length === 0 && state.page > 0 && page.totalPages > 0) {
                state.page = page.totalPages - 1;
                return load();
            }
            renderRows(page);
            renderPagination(page);
        } catch (e) {
            $('customer-rows').replaceChildren(emptyRow('목록을 불러오지 못했습니다.', COLUMN_COUNT));
        }
    }

    function renderRows(page) {
        const tbody = $('customer-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow('조건에 맞는 거래처가 없습니다.', COLUMN_COUNT));
            return;
        }
        tbody.replaceChildren(...page.content.map(customerRow));
    }

    function customerRow(customer) {
        const tr = el('tr', customer.status === 'INACTIVE' ? 'customer-row is-inactive' : 'customer-row');
        tr.appendChild(el('td', 'col-code', customer.customerCode));
        tr.appendChild(el('td', 'col-name', customer.salonName));
        tr.appendChild(el('td', null, customer.ownerName || '-'));
        tr.appendChild(el('td', 'col-muted', customer.ownerPhone || '-'));
        tr.appendChild(el('td', null, customer.salonTel || '-'));
        tr.appendChild(el('td', null, customer.region || '-'));
        const statusCell = el('td');
        statusCell.appendChild(statusTag(customer.status));
        tr.appendChild(statusCell);

        const actions = el('td', 'col-actions');
        actions.appendChild(button('상세', 'btn-secondary', () => openDetail(customer.customerId)));
        actions.appendChild(button('수정', 'btn-secondary', () => openEdit(customer.customerId, customer.ownerPhone != null)));
        if (isAdmin) {
            const active = customer.status === 'ACTIVE';
            actions.appendChild(button(active ? '비활성' : '거래 재개', 'btn-ghost',
                () => changeStatus(customer, active ? 'INACTIVE' : 'ACTIVE')));
            actions.appendChild(button('삭제', 'btn-ghost btn-danger-text', () => deleteCustomer(customer)));
        }
        tr.appendChild(actions);
        return tr;
    }

    function statusTag(status) {
        return el('span', status === 'ACTIVE' ? 'tag tag-success' : 'tag tag-muted', STATUS_LABEL[status] || status);
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('customer-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}곳`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    function applySearchForm() {
        state.keyword = $('search-keyword').value.trim();
        state.region = $('search-region').value.trim();
        state.status = $('search-status').value;
        state.page = 0;
    }

    // ===== 상세 =====

    function detailPath(customerId, unmask) {
        return `/api/v1/customers/${encodeURIComponent(customerId)}` + (unmask ? '?unmask=true' : '');
    }

    async function openDetail(customerId) {
        try {
            detailCustomer = await window.api.get(detailPath(customerId, false));
        } catch (e) {
            return; // api.js 가 공통 알림으로 오류를 보여 준다 (예: 그 사이 삭제됨 404)
        }
        renderDetail(detailCustomer);
        $('customer-detail-dialog').showModal();
    }

    function renderDetail(c) {
        $('detail-code').textContent = c.customerCode;
        $('detail-salon-name').textContent = c.salonName;
        $('detail-status').replaceChildren(statusTag(c.status));
        $('detail-owner-name').textContent = c.ownerName || '-';
        $('detail-owner-phone').textContent = c.ownerPhone || '-';
        $('detail-unmask').hidden = !c.ownerPhoneMasked;
        $('detail-unmask-hint').hidden = !c.ownerPhoneMasked;
        $('detail-salon-tel').textContent = c.salonTel || '-';
        $('detail-business-no').textContent = c.businessNo || '-';
        const address = [c.zipCode ? `(${c.zipCode})` : null, c.address, c.addressDetail].filter(Boolean).join(' ');
        $('detail-address').textContent = address || '-';
        $('detail-region').textContent = c.region || '-';
        $('detail-memo').textContent = c.memo || '-';
        $('detail-dates').textContent = `${formatDateTime(c.createdAt)} / ${formatDateTime(c.updatedAt)}`;
    }

    /** [보기] — 휴대폰 원문 조회 (서버가 누가 언제 봤는지 기록한다) */
    async function unmaskPhone() {
        if (!detailCustomer) {
            return;
        }
        try {
            const full = await window.api.get(detailPath(detailCustomer.customerId, true));
            $('detail-owner-phone').textContent = full.ownerPhone || '-';
            $('detail-unmask').hidden = true;
            $('detail-unmask-hint').hidden = true;
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다
        }
    }

    /** 대화상자를 닫으면 화면에 남은 휴대폰 원문을 지운다 */
    function clearDetail() {
        detailCustomer = null;
        $('detail-owner-phone').textContent = '';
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
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
    }

    // ===== 등록 · 수정 =====

    const FIELDS = {
        salonName: 'customer-salon-name',
        ownerName: 'customer-owner-name',
        ownerPhone: 'customer-owner-phone',
        salonTel: 'customer-salon-tel',
        businessNo: 'customer-business-no',
        zipCode: 'customer-zip-code',
        address: 'customer-address',
        addressDetail: 'customer-address-detail',
        region: 'customer-region',
        memo: 'customer-memo'
    };

    function prepareForm(mode, customer) {
        formDialog = { mode, customer };
        $('customer-form').reset();
        clearError($('customer-error'));
        const edit = mode === 'edit';
        $('customer-dialog-title').textContent = edit ? '거래처 수정' : '거래처 등록';
        $('customer-submit').textContent = edit ? '저장' : '등록';
        $('customer-code-view').hidden = !edit;
        $('customer-code-auto').hidden = edit;
        $('customer-code-text').textContent = edit ? customer.customerCode : '';
        if (edit) {
            Object.entries(FIELDS).forEach(([key, id]) => { $(id).value = customer[key] || ''; });
        }
        $('customer-submit').disabled = false;
        $('customer-dialog').showModal();
        $('customer-salon-name').focus();
    }

    function openCreate() {
        prepareForm('create', null);
    }

    /**
     * 수정 대화상자 — 전체 수정(PUT)이라 모든 칸을 원문으로 채워야 한다.
     * 휴대폰이 있는 거래처만 원문(unmask)으로 불러온다 (그 조회는 서버에 기록된다).
     */
    async function openEdit(customerId, hasPhone) {
        let customer;
        try {
            customer = await window.api.get(detailPath(customerId, hasPhone));
        } catch (e) {
            return;
        }
        if ($('customer-detail-dialog').open) {
            $('customer-detail-dialog').close();
        }
        prepareForm('edit', customer);
    }

    function readForm() {
        const body = {};
        Object.entries(FIELDS).forEach(([key, id]) => { body[key] = $(id).value.trim(); });
        return body;
    }

    async function submitForm(event) {
        event.preventDefault();
        const box = $('customer-error');
        clearError(box);
        const body = readForm();
        if (!body.salonName) {
            showError(box, { detail: '입력값을 확인해 주세요.', errors: [{ reason: '상호를 입력해 주세요.' }] });
            $('customer-salon-name').focus();
            return;
        }

        $('customer-submit').disabled = true;
        try {
            if (formDialog.mode === 'create') {
                const created = await window.api.post('/api/v1/customers', body, { silent: true });
                window.notify?.success(`${created.customerCode} ${created.salonName} 거래처를 등록했습니다.`);
            } else {
                await window.api.put(`/api/v1/customers/${encodeURIComponent(formDialog.customer.customerId)}`, body, { silent: true });
                window.notify?.success('거래처 정보를 저장했습니다.');
            }
            closeForm();
            load();
        } catch (e) {
            showError(box, e);
            $('customer-submit').disabled = false;
        }
    }

    /** 수정 대화상자를 닫을 때 칸에 남은 휴대폰 원문 등을 지운다 */
    function closeForm() {
        $('customer-dialog').close();
    }

    function clearForm() {
        $('customer-form').reset();
        formDialog = { mode: 'create', customer: null };
    }

    // ===== 비활성 · 삭제 (관리자) =====

    async function changeStatus(customer, status) {
        if (status === 'INACTIVE' && !window.confirm(`${customer.customerCode} ${customer.salonName} 를 비활성으로 바꿀까요?\n`
            + '비활성 거래처는 판매 등록 때 거래처 찾기에서 빠집니다. 언제든 [거래 재개] 할 수 있습니다.')) {
            return;
        }
        try {
            await window.api.patch(`/api/v1/customers/${encodeURIComponent(customer.customerId)}`, { status });
            window.notify?.success(status === 'INACTIVE' ? '비활성으로 바꿨습니다.' : '거래를 재개했습니다.');
            load();
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다
        }
    }

    async function deleteCustomer(customer) {
        if (!window.confirm(`${customer.customerCode} ${customer.salonName} 를 삭제할까요?\n`
            + '삭제한 거래처는 목록에서 사라지며, 거래처 코드는 다시 쓰지 않습니다. 거래를 잠시 멈추려면 [비활성] 을 쓰세요.')) {
            return;
        }
        try {
            await window.api.delete(`/api/v1/customers/${encodeURIComponent(customer.customerId)}`);
            window.notify?.success('거래처를 삭제했습니다.');
            load();
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다
        }
    }

    // ===== CSV 다운로드 (T09-04b) =====

    function openExport() {
        window.exporter.open({
            title: '거래처 목록 CSV 다운로드',
            description: '지금 조회된 조건으로 거래처 1곳을 1줄로 내려받습니다 (최대 2만 곳). 대표자명·휴대폰은 가려지고, 주소·메모는 넣지 않습니다.',
            url: '/api/v1/customer-exports',
            body: () => ({ keyword: state.keyword || null, region: state.region || null, status: state.status || null })
        });
    }

    // ===== 이벤트 연결 =====

    $('customer-export').addEventListener('click', openExport);
    $('customer-search').addEventListener('submit', (event) => {
        event.preventDefault();
        applySearchForm();
        load();
    });
    $('search-reset').addEventListener('click', () => {
        $('customer-search').reset(); // 상태는 기본값(거래중)으로 돌아간다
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

    $('customer-create-open').addEventListener('click', openCreate);
    $('customer-form').addEventListener('submit', submitForm);
    $('customer-dialog').addEventListener('close', clearForm);
    $('customer-detail-dialog').addEventListener('close', clearDetail);
    $('detail-unmask').addEventListener('click', unmaskPhone);
    $('detail-edit').addEventListener('click', () => {
        if (detailCustomer) {
            openEdit(detailCustomer.customerId, detailCustomer.ownerPhone != null);
        }
    });
    bindDialogClose();

    // ===== 시작 =====

    load();
})(window, document);
