/*
 * 화면 공통 도우미 (window.ui) — T03-04
 *
 * 여러 화면이 같이 쓰는 DOM·대화상자·숫자·날짜(T10-03) 표시 도구. 화면 스크립트는 다시 만들지 말고 이것을 쓴다.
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

    // ===== 날짜·일시 (T10-03 — 화면마다 복사돼 있던 것을 모음, 계획 docs/11-common-parts-plan.md 3장) =====
    // 모두 **브라우저(PC) 시간대** 기준이다 (운영 PC 는 한국 시간). 서버가 정한 기준일이 있으면 그것을 쓴다 (대시보드 baseDate 등).
    // 화면 JS 에 같은 함수를 다시 만들거나 padStart 로 날짜를 직접 조립하지 않는다 — DateHelperGuardTest 가 검사.

    /** 두 자리 숫자 ("7" → "07") */
    function pad2(n) {
        return String(n).padStart(2, '0');
    }

    /** Date → 날짜 칸(<input type="date">)·API 의 날짜 값 "2026-12-17" */
    function toDateValue(date) {
        return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
    }

    /** 오늘 날짜 값 "2026-12-17" */
    function today() {
        return toDateValue(new Date());
    }

    /**
     * 오늘을 포함한 최근 n일 기간 { from, to } — 예: 12월 17일의 최근 7일 = 12-11 ~ 12-17.
     * 달·해가 바뀌는 날짜는 Date 가 알아서 넘긴다 (1월 1일의 최근 7일 = 지난해 12-26 ~).
     */
    function recentDays(n) {
        const now = new Date();
        const start = new Date(now.getFullYear(), now.getMonth(), now.getDate() - (n - 1));
        return { from: toDateValue(start), to: toDateValue(now) };
    }

    /** 이번 달 기간 { from: 1일, to: 말일 } — 다음 달 0일 = 이번 달 말일 (2월은 28·29일) */
    function thisMonth() {
        const now = new Date();
        return {
            from: toDateValue(new Date(now.getFullYear(), now.getMonth(), 1)),
            to: toDateValue(new Date(now.getFullYear(), now.getMonth() + 1, 0))
        };
    }

    /**
     * 서버 일시(ISO 문자열) → "2026-12-17 14:30" (options.seconds 면 "2026-12-17 14:30:15").
     * 값이 없으면 "-", 읽을 수 없는 값이면 받은 글자 그대로 (NaN 이 화면에 나오지 않게).
     * 표시 규칙 (2026-12-17 사용자 결정 — 지금 모양 유지): 기록 화면(감사 로그·접속기록)만 초까지, 나머지는 분까지.
     */
    function formatDateTime(value, options) {
        if (!value) {
            return '-';
        }
        const d = new Date(value);
        if (Number.isNaN(d.getTime())) {
            return String(value);
        }
        const time = `${pad2(d.getHours())}:${pad2(d.getMinutes())}` + (options && options.seconds ? `:${pad2(d.getSeconds())}` : '');
        return `${toDateValue(d)} ${time}`;
    }

    /** 서버 일시(ISO 문자열) → 날짜만 "2026-12-17". 값이 없으면 "-", 읽을 수 없으면 받은 글자 그대로 */
    function formatDate(value) {
        if (!value) {
            return '-';
        }
        const d = new Date(value);
        return Number.isNaN(d.getTime()) ? String(value) : toDateValue(d);
    }

    window.ui = Object.freeze({
        el, button, showError, clearError, formatNumber, intValue, emptyRow, bindDialogClose,
        toDateValue, today, recentDays, thisMonth, formatDateTime, formatDate
    });
})(window, document);
