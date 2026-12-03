/*
 * 화면 공통 도우미 (window.ui) — T03-04
 *
 * 여러 화면이 같이 쓰는 DOM·대화상자·숫자 표시 도구. 화면 스크립트는 다시 만들지 말고 이것을 쓴다.
 *   const { el, button, showError, clearError, formatNumber } = window.ui;
 *
 * 보안: 문구는 모두 textContent / createElement 로 넣는다 (innerHTML 금지 — TemplateSecurityRulesTest 가 검사).
 * (T02-03 사용자 관리 화면 admin-users.js 는 이 파일 이전에 만들어져 같은 도구를 자체로 갖고 있다)
 */
(function (window, document) {
    'use strict';

    /** 요소를 만들고 클래스·글자를 넣는다 (글자는 textContent — 이스케이프됨) */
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

    /** 작은 버튼 (type=button) + 클릭 동작 */
    function button(text, className, onClick) {
        const b = el('button', 'btn btn-sm ' + className, text);
        b.type = 'button';
        b.addEventListener('click', onClick);
        return b;
    }

    /** 대화상자 안 오류 상자에 서버 문구(detail)와 항목별 사유(errors[].reason)를 보여 준다 */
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

    /** 숫자 → "9,000" (없으면 "-") */
    function formatNumber(value) {
        if (value === null || value === undefined || value === '') {
            return '-';
        }
        return Number(value).toLocaleString('ko-KR');
    }

    /**
     * 숫자 입력 칸의 값 → 정수 또는 null(비어 있음). 숫자가 아니면 NaN 을 돌려 화면에서 걸러낸다.
     */
    function intValue(input) {
        const raw = input.value.trim();
        if (raw === '') {
            return null;
        }
        return /^-?\d+$/.test(raw) ? Number(raw) : NaN;
    }

    /** 표의 "내용 없음" 한 줄 */
    function emptyRow(message, colSpan) {
        const tr = el('tr');
        const td = el('td', 'table-empty', message);
        td.colSpan = colSpan;
        tr.appendChild(td);
        return tr;
    }

    /** data-dialog-close 버튼을 누르면 가장 가까운 <dialog> 를 닫는다 (화면 시작 시 한 번) */
    function bindDialogClose(root) {
        (root || document).querySelectorAll('[data-dialog-close]').forEach((b) =>
            b.addEventListener('click', () => b.closest('dialog').close()));
    }

    window.ui = Object.freeze({ el, button, showError, clearError, formatNumber, intValue, emptyRow, bindDialogClose });
})(window, document);
