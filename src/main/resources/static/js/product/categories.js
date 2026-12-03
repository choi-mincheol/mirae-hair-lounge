/*
 * 카테고리 관리 화면 스크립트 — T03-04 (설계: docs/menus/M03-product.md 3.1, F-PRD-01)
 *
 * - 목록: GET /api/v1/product-categories (사용 안 함 포함, 정렬 순서대로 배열)
 * - 등록: POST, 수정: PUT /{id} (이름·순서·사용 여부, 코드는 바꿀 수 없음), 삭제: DELETE /{id}
 * - 상품이 있는 카테고리 삭제는 서버가 409 로 막는다 — 화면은 미리 안내하고 [사용 안 함] 을 권한다
 * - 관리 버튼·대화상자는 관리자에게만 그려진다(템플릿). 실제 권한은 서버가 검사한다
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지).
 */
(function (window, document) {
    'use strict';

    const { el, button, showError, clearError, formatNumber, intValue, emptyRow, bindDialogClose } = window.ui;
    const $ = (id) => document.getElementById(id);

    const CODE_PATTERN = /^[A-Z]{2,5}$/;
    const isAdmin = !!$('category-dialog');
    const COLUMNS = isAdmin ? 6 : 5;

    /** 지금 목록 (새 카테고리의 기본 정렬 순서 계산용) */
    let categories = [];
    /** 수정 중인 카테고리 (등록이면 null) */
    let editing = null;

    async function load() {
        try {
            categories = await window.api.get('/api/v1/product-categories');
            render();
        } catch (e) {
            $('category-rows').replaceChildren(emptyRow('목록을 불러오지 못했습니다.', COLUMNS));
        }
    }

    function render() {
        const tbody = $('category-rows');
        const active = categories.filter((c) => c.active).length;
        $('category-summary').textContent = `총 ${categories.length}개 · 사용 ${active}개`;
        if (categories.length === 0) {
            tbody.replaceChildren(emptyRow('등록된 카테고리가 없습니다.', COLUMNS));
            return;
        }
        tbody.replaceChildren(...categories.map((category) => {
            const tr = el('tr');
            tr.appendChild(el('td', 'col-num', String(category.sortOrder)));
            tr.appendChild(el('td', 'col-code', category.categoryCode));
            tr.appendChild(el('td', null, category.categoryName));
            tr.appendChild(el('td', 'col-num', formatNumber(category.productCount)));
            const activeCell = el('td');
            activeCell.appendChild(category.active
                ? el('span', 'tag tag-success', '사용')
                : el('span', 'tag tag-muted', '사용 안 함'));
            tr.appendChild(activeCell);
            if (isAdmin) {
                const actions = el('td', 'col-actions');
                actions.appendChild(button('수정', 'btn-secondary', () => openEdit(category)));
                actions.appendChild(button('삭제', 'btn-ghost btn-danger-text', () => remove(category)));
                tr.appendChild(actions);
            }
            return tr;
        }));
    }

    // ===== 등록 · 수정 =====

    function openDialog(title, submitText) {
        $('category-form').reset();
        $('category-dialog-title').textContent = title;
        $('category-submit').textContent = submitText;
        clearError($('category-error'));
        $('category-submit').disabled = false;
    }

    function openCreate() {
        editing = null;
        openDialog('카테고리 등록', '등록');
        $('category-code-field').hidden = false;
        $('category-code-view').hidden = true;
        $('category-active-field').hidden = true;
        // 기본 정렬 순서: 지금 가장 큰 값 + 10 (사이에 끼워 넣을 여유)
        const max = categories.reduce((m, c) => Math.max(m, c.sortOrder), 0);
        $('category-sort').value = String(Math.min(max + 10, 9999));
        $('category-dialog').showModal();
        $('category-code').focus();
    }

    function openEdit(category) {
        editing = category;
        openDialog('카테고리 수정', '저장');
        $('category-code-field').hidden = true;
        $('category-code-view').hidden = false;
        $('category-code-text').textContent = category.categoryCode;
        $('category-active-field').hidden = false;
        $('category-name').value = category.categoryName;
        $('category-sort').value = String(category.sortOrder);
        $('category-active').checked = category.active;
        $('category-dialog').showModal();
        $('category-name').focus();
    }

    async function submit(event) {
        event.preventDefault();
        const box = $('category-error');
        clearError(box);
        const errors = [];
        const categoryName = $('category-name').value.trim();
        const sortOrder = intValue($('category-sort'));
        let categoryCode = null;
        if (!editing) {
            categoryCode = $('category-code').value.trim().toUpperCase();
            if (!CODE_PATTERN.test(categoryCode)) {
                errors.push('카테고리 코드는 영문 대문자 2~5자로 입력해 주세요.');
            }
        }
        if (!categoryName) {
            errors.push('이름을 입력해 주세요.');
        }
        if (sortOrder === null || Number.isNaN(sortOrder) || sortOrder < 0 || sortOrder > 9999) {
            errors.push('정렬 순서는 0 ~ 9999 사이의 정수로 입력해 주세요.');
        }
        if (errors.length) {
            showError(box, { detail: '입력값을 확인해 주세요.', errors: errors.map((reason) => ({ reason })) });
            return;
        }

        $('category-submit').disabled = true;
        try {
            if (editing) {
                await window.api.put(`/api/v1/product-categories/${encodeURIComponent(editing.categoryId)}`,
                    { categoryName, sortOrder, active: $('category-active').checked }, { silent: true });
                window.notify?.success('카테고리를 저장했습니다.');
            } else {
                await window.api.post('/api/v1/product-categories', { categoryCode, categoryName, sortOrder }, { silent: true });
                window.notify?.success(`${categoryCode} ${categoryName} 카테고리를 등록했습니다.`);
            }
            $('category-dialog').close();
            load();
        } catch (e) {
            showError(box, e);
            $('category-submit').disabled = false;
        }
    }

    // ===== 삭제 =====

    async function remove(category) {
        if (category.productCount > 0) {
            window.notify?.info(`${category.categoryName} 에 상품이 ${category.productCount}개 있어 삭제할 수 없습니다. `
                + '숨기려면 [수정] 에서 사용을 꺼 주세요.');
            return;
        }
        if (!window.confirm(`${category.categoryCode} ${category.categoryName} 카테고리를 삭제할까요?`)) {
            return;
        }
        try {
            await window.api.delete(`/api/v1/product-categories/${encodeURIComponent(category.categoryId)}`, { silent: true });
            window.notify?.success('카테고리를 삭제했습니다.');
            load();
        } catch (e) {
            if (e.code === 'CATEGORY_IN_USE') {
                // 상품 수는 삭제되지 않은 상품만 세지만, 삭제 판단은 삭제한 상품(판매 이력 보존)까지 본다
                window.notify?.error('삭제할 수 없습니다. 이 카테고리로 등록했던 상품(삭제한 상품 포함)의 기록이 남아 있습니다. '
                    + '숨기려면 [수정] 에서 사용을 꺼 주세요.');
            } else {
                window.notify?.error(e.detail || '삭제하지 못했습니다.');
            }
            load();
        }
    }

    if (isAdmin) {
        $('category-create-open').addEventListener('click', openCreate);
        $('category-form').addEventListener('submit', submit);
        bindDialogClose();
    }

    load();
})(window, document);
