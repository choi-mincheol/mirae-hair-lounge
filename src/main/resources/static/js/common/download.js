/*
 * CSV 다운로드 사유 대화상자 — T09-04 공통 (설계: docs/menus/M09-system.md 1.2, ISMS P-3)
 *
 * 쓰는 법 (목록 화면):
 *   1) 템플릿에 <th:block th:replace="~{fragments/export-dialog :: dialog}"> 를 넣고, 이 파일을 화면 스크립트보다 앞에 둔다
 *   2) [CSV 다운로드] 버튼에서 exporter.open({ title, description, url, body: () => ({ ...지금 조회 조건 }) })
 *      → 사유를 고르고 [내려받기] → POST url { ...body(), reason: { type, text } } → 파일 저장 → 성공 알림
 *
 * - 사유를 고르지 않거나 "기타" 인데 입력이 비면 서버에 보내지 않고 대화상자에 안내
 * - 서버 오류(기간 없음·2만 건 초과 등)는 대화상자 안에 보여 주고 닫지 않는다 (silent)
 * - body 는 누를 때 읽는다 — 목록의 "지금 조회된" 조건을 쓰게 (입력만 바꾸고 조회하지 않은 값은 쓰지 않는 쪽은 화면이 정한다)
 * 보안: 문구는 textContent (innerHTML 금지).
 */
(function (window, document) {
    'use strict';

    const $ = (id) => document.getElementById(id);
    const dialog = $('export-dialog');
    if (!dialog) {
        return;
    }
    const form = $('export-form');
    const textField = $('export-text-field');
    const text = $('export-text');
    const errorBox = $('export-error');
    const submit = $('export-submit');
    let current = null;

    /** 고른 사유 값 (없으면 '') */
    function selectedReason() {
        const checked = Array.from(form.querySelectorAll('input[name="export-reason"]')).find((r) => r.checked);
        return checked ? checked.value : '';
    }

    function syncTextField() {
        textField.hidden = selectedReason() !== 'OTHER';
    }

    /** 대화상자를 연다 — 이전 선택·입력·오류는 지운다 */
    function open(options) {
        current = options;
        $('export-title').textContent = options.title || 'CSV 다운로드';
        $('export-desc').textContent = options.description || '지금 목록의 조회 조건으로 내려받습니다.';
        form.querySelectorAll('input[name="export-reason"]').forEach((r) => { r.checked = false; });
        text.value = '';
        syncTextField();
        window.ui.clearError(errorBox);
        submit.disabled = false;
        dialog.showModal();
    }

    async function onSubmit(event) {
        event.preventDefault();
        if (!current) {
            return;
        }
        const type = selectedReason();
        if (!type) {
            window.ui.showError(errorBox, { detail: '다운로드 사유를 골라 주세요.' });
            return;
        }
        const reasonText = text.value.trim();
        if (type === 'OTHER' && !reasonText) {
            window.ui.showError(errorBox, { detail: '기타 사유를 입력해 주세요.' });
            text.focus();
            return;
        }
        window.ui.clearError(errorBox);
        submit.disabled = true;
        try {
            const body = Object.assign({}, current.body(), { reason: { type, text: type === 'OTHER' ? reasonText : null } });
            const file = await window.api.download(current.url, body, { silent: true });
            dialog.close();
            const rows = file.rowCount === null ? '' : ` (${window.ui.formatNumber(file.rowCount)}건)`;
            window.notify.success(`${file.fileName}${rows} 을(를) 내려받았습니다.`);
        } catch (e) {
            window.ui.showError(errorBox, e);
        } finally {
            submit.disabled = false;
        }
    }

    form.querySelectorAll('input[name="export-reason"]').forEach((r) => r.addEventListener('change', syncTextField));
    form.addEventListener('submit', onSubmit);
    window.ui.bindDialogClose(dialog);

    window.exporter = Object.freeze({ open });
})(window, document);
