/*
 * 로그인 화면 스크립트 — T01-04 (설계: docs/menus/M01-auth.md 1장)
 *
 * - 엔터 키 또는 [로그인] 버튼 → POST /api/v1/auth/sessions (api.js — CSRF 헤더 자동 첨부)
 * - 성공: 서버가 로그인 세션을 만들고 세션 쿠키(MIRAE_SID, HttpOnly)를 내려준다(JS 가 다룰 일 없음).
 *         비밀번호 변경이 필요한 계정이면 /my/password, 아니면 /dashboard 로 이동
 * - 실패: 서버 문구를 폼 아래에 표시하고, 비밀번호 칸만 비운 뒤 다시 입력하게 한다
 *         (silent: 공통 알림 대신 폼 안에 표시)
 */
(function (window, document) {
    'use strict';

    const form = document.getElementById('login-form');
    const loginId = document.getElementById('loginId');
    const password = document.getElementById('password');
    const error = document.getElementById('login-error');
    const submit = document.getElementById('login-submit');

    function showError(message) {
        error.textContent = message;
        error.hidden = false;
    }

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        error.hidden = true;

        if (!loginId.value.trim() || !password.value) {
            showError('아이디와 비밀번호를 입력해 주세요.');
            (loginId.value.trim() ? password : loginId).focus();
            return;
        }

        submit.disabled = true;
        try {
            const user = await window.api.post('/api/v1/auth/sessions',
                { loginId: loginId.value.trim(), password: password.value }, { silent: true });
            window.location.assign(user && user.mustChangePassword ? '/my/password' : '/dashboard');
        } catch (e) {
            showError(e.detail || '로그인하지 못했습니다. 잠시 후 다시 시도해 주세요.');
            password.value = '';
            password.focus();
            submit.disabled = false;
        }
    });
})(window, document);
