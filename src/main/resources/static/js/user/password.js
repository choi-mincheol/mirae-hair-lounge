/*
 * 비밀번호 변경 화면 스크립트 — T01-06 (설계: docs/menus/M01-auth.md 1장, F-AUTH-05·06)
 *
 * - 화면을 열면 GET /api/v1/users/me 로 아이디·변경 필요 여부·90일 경과 여부를 받아 안내 문구를 보여 준다
 * - 새 비밀번호를 입력할 때마다 규칙 충족 여부를 표시한다 (서버 PasswordPolicy 와 같은 규칙 — 최종 검사는 서버)
 * - 제출: PUT /api/v1/users/me/password → 성공(204)하면 알림 후 대시보드로 이동
 *         (서버가 현재 로그인 세션의 변경 강제 표시를 내려 즉시 풀린다 — 다른 세션은 종료)
 * - 실패: 서버 문구와 위반 항목(errors[])을 폼 아래에 표시 (silent: 공통 알림 대신 폼 안에 표시)
 * - 보안: 비밀번호는 콘솔·저장소에 남기지 않는다. 문구는 textContent 로만 넣는다 (innerHTML 금지)
 */
(function (window, document) {
    'use strict';

    const MAX_LENGTH = 64;
    const MAX_REPEAT = 3;

    const form = document.getElementById('password-form');
    const current = document.getElementById('currentPassword');
    const next = document.getElementById('newPassword');
    const confirm = document.getElementById('newPasswordConfirm');
    const confirmState = document.getElementById('confirm-state');
    const errorBox = document.getElementById('password-error');
    const errorText = document.getElementById('password-error-text');
    const errorList = document.getElementById('password-error-list');
    const submit = document.getElementById('password-submit');
    const rules = Array.from(document.querySelectorAll('#password-rules [data-rule]'));

    /** 아이디 포함 검사용 — 내 정보 조회 후 채운다 */
    let loginId = '';

    /** 서버 PasswordPolicy 와 같은 규칙 (문자 종류: 영문 / 숫자 / 그 밖의 출력 가능한 ASCII) */
    function evaluate(password) {
        const allowed = /^[\x21-\x7E]*$/.test(password);
        const kinds = [/[A-Za-z]/, /[0-9]/, /[\x21-\x2F\x3A-\x40\x5B-\x60\x7B-\x7E]/]
            .filter((re) => re.test(password)).length;
        let repeated = false;
        for (let i = 0, run = 1; i < password.length; i++) {
            run = i > 0 && password[i] === password[i - 1] ? run + 1 : 1;
            if (run >= MAX_REPEAT) { repeated = true; break; }
        }
        return {
            combination: (kinds >= 3 && password.length >= 8) || (kinds === 2 && password.length >= 10),
            length: password.length > 0 && password.length <= MAX_LENGTH,
            characters: password.length > 0 && allowed,
            loginId: password.length > 0 && !(loginId && password.toLowerCase().includes(loginId.toLowerCase())),
            repeat: password.length > 0 && !repeated
        };
    }

    function renderRules() {
        const value = next.value;
        const result = evaluate(value);
        rules.forEach((li) => {
            if (!value) {
                li.removeAttribute('data-ok');
            } else {
                li.dataset.ok = String(result[li.dataset.rule]);
            }
        });
        renderConfirm();
    }

    function renderConfirm() {
        if (!confirm.value) {
            confirmState.textContent = '';
            delete confirmState.dataset.ok;
            return;
        }
        const same = confirm.value === next.value;
        confirmState.textContent = same ? '새 비밀번호와 같습니다.' : '새 비밀번호와 같지 않습니다.';
        confirmState.dataset.ok = String(same);
    }

    function showError(message, errors) {
        errorText.textContent = message;
        errorList.replaceChildren(...(errors || []).map((e) => {
            const li = document.createElement('li');
            li.textContent = e.reason;
            return li;
        }));
        errorBox.hidden = false;
    }

    async function loadMe() {
        try {
            const me = await window.api.get('/api/v1/users/me', { silent: true });
            loginId = me.loginId || '';
            document.getElementById('password-required').hidden = !me.mustChangePassword;
            document.getElementById('password-expired').hidden = me.mustChangePassword || !me.passwordExpired;
            renderRules();
        } catch (e) {
            // 안내 문구만 못 보여 줄 뿐 변경은 가능 (아이디 포함 검사는 서버가 최종 확인)
        }
    }

    next.addEventListener('input', renderRules);
    confirm.addEventListener('input', renderConfirm);

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        errorBox.hidden = true;

        if (!current.value || !next.value || !confirm.value) {
            showError('현재 비밀번호, 새 비밀번호, 새 비밀번호 확인을 모두 입력해 주세요.');
            return;
        }
        if (next.value !== confirm.value) {
            showError('새 비밀번호와 확인 입력이 같지 않습니다.');
            confirm.focus();
            return;
        }

        submit.disabled = true;
        try {
            await window.api.put('/api/v1/users/me/password', {
                currentPassword: current.value,
                newPassword: next.value,
                newPasswordConfirm: confirm.value
            }, { silent: true });
            form.reset();
            window.notify?.success('비밀번호를 변경했습니다. 다른 곳의 로그인은 종료되었습니다.');
            window.setTimeout(() => window.location.assign('/dashboard'), 1200);
        } catch (e) {
            showError(e.detail || '비밀번호를 변경하지 못했습니다. 잠시 후 다시 시도해 주세요.', e.errors);
            if (e.code === 'CURRENT_PASSWORD_MISMATCH') {
                current.value = '';
                current.focus();
            }
            submit.disabled = false;
        }
    });

    loadMe();
})(window, document);
