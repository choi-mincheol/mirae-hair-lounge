/*
 * 대시보드 화면 스크립트 — T00-06
 *
 * "서버 상태" 카드: /actuator/health 를 조회해 DB·Redis 를 포함한 전체 상태를 보여 준다.
 * - 정상(200, status=UP) → "정상"
 * - 이상(503, status=DOWN) → "점검 필요" — 화면에서 직접 표시하므로 공통 오류 알림은 띄우지 않는다(silent)
 * - 연결 실패(서버 꺼짐 등) → "연결 실패"
 *
 * 매출 요약 등 실제 대시보드 기능은 T07-02 에서 추가한다.
 */
(function (window, document) {
    'use strict';

    const statusElement = document.getElementById('server-status');
    const textElement = document.getElementById('server-status-text');
    const refreshButton = document.getElementById('server-status-refresh');

    /** 상태 표시를 바꾼다. state: checking | up | down (색은 CSS 의 data-state 규칙) */
    function render(state, text) {
        statusElement.dataset.state = state;
        textElement.textContent = text;
    }

    async function checkServer() {
        render('checking', '확인 중…');
        refreshButton.disabled = true;
        try {
            const health = await window.api.get('/actuator/health', { silent: true });
            if (health && health.status === 'UP') {
                render('up', '정상');
            } else {
                render('down', '점검 필요');
            }
        } catch (error) {
            // 503(DOWN)은 서버가 상태를 알려 준 것이고, status 0 은 서버 자체에 연결하지 못한 것이다
            render('down', error.status === 0 ? '연결 실패' : '점검 필요 (DB 또는 Redis 연결 확인)');
        } finally {
            refreshButton.disabled = false;
        }
    }

    refreshButton.addEventListener('click', checkServer);
    checkServer();
})(window, document);
