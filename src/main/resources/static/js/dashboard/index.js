/*
 * 대시보드 화면 스크립트 — T00-06 서버 상태, T07-02 요약·차트·목록 (설계: docs/menus/M07-dashboard.md 1·3.2장)
 *
 * 칸마다 따로 불러온다 — 하나가 실패해도 다른 칸은 보이고, 실패한 칸에만 안내 문구가 나온다 (공통 알림은 띄우지 않음, silent).
 * - 요약 카드·관리자 할 일: GET /api/v1/dashboard-summaries/current
 *     전월 대비 = (이번 달 − 전월 같은 기간) / 전월 같은 기간. 전월이 0 이면 "전월 매출 없음"
 * - 일별 매출: GET /api/v1/sales-statistics?groupBy=day&from=(기준일−29일)&to=기준일 — 최근 30일
 *     기준일은 요약 응답의 baseDate (서버의 한국 날짜) — PC 시계가 틀려도 맞다. 요약이 실패하면 브라우저 날짜로
 * - 상위 상품·거래처: GET /api/v1/sales-statistics?groupBy=product|customer (기간을 비우면 서버가 이번 달 1일~오늘, 상위 5)
 * - 재고 부족: GET /api/v1/inventories?belowSafety=true&sort=quantity,asc&size=10 — 재고 화면과 같은 기준
 * - 이번 주 연락할 미용실 (T09-03): GET /api/v1/repurchase-reminders — 서버가 예상일 순 10곳 + 전체 수를 준다.
 *     남은 날(daysUntil) 음수 "n일 지남" / 0 "오늘" / 양수 "n일 후". 상호 → 그 거래처 판매 목록(/sales-orders?customerId=)
 * - 서버 상태: GET /actuator/health (정상 200 UP / 이상 503 DOWN / 연결 실패)
 * - 열 때 한 번 + [새로고침]. 자동 갱신은 하지 않는다 (2026-12-08 사용자 결정)
 *
 * 막대: 최댓값 대비 비율을 0~20 단계(5% 단위)로 바꿔 data-level 에 넣으면 app.css 21절이 높이·너비를 정한다
 *       (CSP 가 style 속성을 막으므로 style 을 쓰지 않는다). 매출이 있으면 최소 1단계로 보이게 한다.
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지).
 */
(function (window, document) {
    'use strict';

    const { el, formatNumber } = window.ui;
    const $ = (id) => document.getElementById(id);

    const DAYS = 30;
    const LEVELS = 20;
    const LOW_STOCK_SIZE = 10;
    const UNIT_LABEL = { EA: '개', BOTTLE: '병', BOX: '박스', SET: '세트' };

    // ===== 도우미 =====

    /** 원 단위 표시 */
    const won = (value) => formatNumber(value) + '원';

    /** 값 → 막대 단계 (0~20). 0 이 아닌 값은 최소 1단계 */
    function level(value, max) {
        const n = Number(value) || 0;
        if (n <= 0 || max <= 0) {
            return 0;
        }
        return Math.max(1, Math.round((n / max) * LEVELS));
    }

    /** 'yyyy-MM-dd' → 그 날짜에서 days 만큼 더한 'yyyy-MM-dd' (UTC 로 계산해 시간대·서머타임 영향 없음) */
    function addDays(isoDate, days) {
        const [y, m, d] = isoDate.split('-').map(Number);
        const date = new Date(Date.UTC(y, m - 1, d + days));
        return date.toISOString().slice(0, 10);
    }

    /** 브라우저 날짜 'yyyy-MM-dd' (요약을 못 받았을 때만 사용) */
    function browserToday() {
        const now = new Date();
        return [now.getFullYear(), String(now.getMonth() + 1).padStart(2, '0'), String(now.getDate()).padStart(2, '0')].join('-');
    }

    /** '2026-12-08' → '12월 8일' */
    function monthDay(isoDate) {
        const [, m, d] = isoDate.split('-').map(Number);
        return `${m}월 ${d}일`;
    }

    /** 목록에 안내 한 줄만 남긴다 (불러오는 중·없음·실패) */
    function showListMessage(list, message) {
        list.replaceChildren(el('li', 'rank-empty', message));
    }

    // ===== 요약 카드 · 관리자 할 일 =====

    async function loadSummary() {
        try {
            const s = await window.api.get('/api/v1/dashboard-summaries/current', { silent: true });
            $('summary-error').hidden = true;
            $('dash-base-date').textContent = `기준일 ${s.baseDate}`;
            $('kpi-today-sales').textContent = won(s.todaySales);
            $('kpi-today-count').textContent = `확정 ${formatNumber(s.todayCount)}건`;
            $('kpi-month-sales').textContent = won(s.monthSales);
            $('kpi-month-count').textContent = `확정 ${formatNumber(s.monthCount)}건`;
            renderDelta(Number(s.monthSales), Number(s.prevMonthSameDaySales));
            $('kpi-draft-count').textContent = `${formatNumber(s.draftCount)}건`;
            $('kpi-low-stock-count').textContent = `${formatNumber(s.lowStockCount)}개`;
            $('kpi-draft-link').classList.toggle('is-attention', s.draftCount > 0);
            $('kpi-low-stock-link').classList.toggle('is-attention', s.lowStockCount > 0);
            renderAdminTodo(s);
            return s.baseDate;
        } catch (e) {
            $('summary-error').hidden = false;
            ['kpi-today-sales', 'kpi-month-sales', 'kpi-draft-count', 'kpi-low-stock-count'].forEach((id) => { $(id).textContent = '-'; });
            ['kpi-today-count', 'kpi-month-count', 'kpi-month-delta', 'dash-base-date'].forEach((id) => { $(id).textContent = ''; });
            return null;
        }
    }

    /** 전월 같은 기간 대비 증감 — ▲/▼ 기호 + 색(data-trend). 전월이 0 이면 비교하지 않는다 */
    function renderDelta(month, prev) {
        const box = $('kpi-month-delta');
        box.title = `전월 같은 기간 ${won(prev)}`;
        if (!(prev > 0)) {
            box.dataset.trend = 'flat';
            box.textContent = '전월 같은 기간 매출 없음';
            return;
        }
        const pct = Math.round(((month - prev) / prev) * 100);
        if (pct > 0) {
            box.dataset.trend = 'up';
            box.textContent = `전월 같은 기간 대비 ▲${formatNumber(pct)}%`;
        } else if (pct < 0) {
            box.dataset.trend = 'down';
            box.textContent = `전월 같은 기간 대비 ▼${formatNumber(-pct)}%`;
        } else {
            box.dataset.trend = 'flat';
            box.textContent = '전월 같은 기간과 같음';
        }
    }

    /** 관리자 칸은 관리자 HTML 에만 있다 — 칸이 없거나 응답에 값이 없으면 아무것도 하지 않는다 */
    function renderAdminTodo(s) {
        if (!$('admin-todo')) {
            return;
        }
        if (s.lockedUserCount !== undefined) {
            $('admin-locked').textContent = `${formatNumber(s.lockedUserCount)}개`;
            $('admin-locked').classList.toggle('is-attention', s.lockedUserCount > 0);
        }
        if (s.inactiveUserCount !== undefined) {
            $('admin-inactive').textContent = `${formatNumber(s.inactiveUserCount)}개`;
            $('admin-inactive').classList.toggle('is-attention', s.inactiveUserCount > 0);
        }
    }

    // ===== 일별 매출 (최근 30일) =====

    async function loadDaily(baseDate) {
        const to = baseDate || browserToday();
        const from = addDays(to, -(DAYS - 1));
        const chart = $('daily-chart');
        try {
            const rows = await window.api.get('/api/v1/sales-statistics', { query: { groupBy: 'day', from, to }, silent: true });
            const max = Math.max(0, ...rows.map((r) => Number(r.amount)));
            chart.replaceChildren(...rows.map((r) => dayBar(r, max, to)));
            const total = rows.reduce((sum, r) => sum + Number(r.amount), 0);
            const best = rows.reduce((a, r) => (Number(r.amount) > Number(a.amount) ? r : a), rows[0]);
            $('daily-caption').textContent = total > 0
                ? `30일 합계 ${won(total)} · 최고 ${monthDay(best.key)} ${won(best.amount)}`
                : '최근 30일 동안 확정한 판매가 없습니다.';
            $('daily-axis-start').textContent = monthDay(from);
            $('daily-axis-end').textContent = `${monthDay(to)} (오늘)`;
        } catch (e) {
            chart.replaceChildren();
            $('daily-caption').textContent = '일별 매출을 불러오지 못했습니다.';
            $('daily-axis-start').textContent = '';
            $('daily-axis-end').textContent = '';
        }
    }

    /** 하루 막대 — 마우스를 올리면 날짜·금액·건수, 화면 낭독기는 숨은 글자로 */
    function dayBar(row, max, today) {
        const label = `${monthDay(row.key)} ${won(row.amount)} (${formatNumber(row.count)}건)`;
        const li = el('li', 'bar' + (row.key === today ? ' is-today' : ''));
        li.dataset.level = String(level(row.amount, max));
        li.title = label;
        li.append(el('span', 'bar-fill'), el('span', 'sr-only', label));
        return li;
    }

    // ===== 상위 상품 · 거래처 (이번 달 TOP5) =====

    async function loadTop(groupBy, listId, emptyMessage) {
        const list = $(listId);
        try {
            const rows = await window.api.get('/api/v1/sales-statistics', { query: { groupBy }, silent: true });
            if (rows.length === 0) {
                showListMessage(list, emptyMessage);
                return;
            }
            const max = Math.max(...rows.map((r) => Number(r.amount)));
            list.replaceChildren(...rows.map((r, i) => rankItem(i + 1, r, max)));
        } catch (e) {
            showListMessage(list, '불러오지 못했습니다.');
        }
    }

    /** 순위 한 줄: 순위 · 이름(코드) · 금액 · 건수 + 가로 막대 */
    function rankItem(rank, row, max) {
        const li = el('li', 'rank-item');
        const head = el('div', 'rank-head');
        head.append(
            el('span', 'rank-no', String(rank)),
            el('span', 'rank-name', row.label || row.key),
            el('span', 'rank-amount', won(row.amount)));
        const meta = el('div', 'rank-meta', `${row.key} · 판매 ${formatNumber(row.count)}건`);
        const bar = el('div', 'hbar');
        bar.dataset.level = String(level(row.amount, max));
        bar.setAttribute('aria-hidden', 'true');
        bar.append(el('span', 'bar-fill'));
        li.append(head, bar, meta);
        return li;
    }

    // ===== 재고 부족 (현재고 적은 순 10개) =====

    async function loadLowStock() {
        const list = $('low-stock-list');
        try {
            const page = await window.api.get('/api/v1/inventories', {
                query: { belowSafety: 'true', sort: 'quantity,asc', page: 0, size: LOW_STOCK_SIZE }, silent: true
            });
            $('low-stock-more').textContent = page.totalElements > 0 ? `전체 보기 (${formatNumber(page.totalElements)}개)` : '재고 화면';
            if (page.content.length === 0) {
                showListMessage(list, '안전재고 미달 옵션이 없습니다.');
                return;
            }
            list.replaceChildren(...page.content.map(stockItem));
        } catch (e) {
            showListMessage(list, '재고 부족 목록을 불러오지 못했습니다.');
        }
    }

    /** 재고 부족 한 줄: 상품명 / 옵션명 · 현재고 / 안전재고 (목록 전체가 미달이라 색은 강조일 뿐, 구분은 "현재고 / 안전" 숫자로) */
    function stockItem(stock) {
        const unit = UNIT_LABEL[stock.unit] || '';
        const li = el('li', 'stock-item');
        const name = el('span', 'stock-name', stock.productName);
        if (stock.optionName) {
            name.append(el('span', 'inventory-option', ` / ${stock.optionName}`));
        }
        const qty = el('span', 'stock-qty');
        qty.append(
            el('strong', 'stock-short', `${formatNumber(stock.quantity)}${unit}`),
            document.createTextNode(` / 안전 ${formatNumber(stock.safetyStock)}${unit}`));
        li.append(name, qty);
        return li;
    }

    // ===== 이번 주 연락할 미용실 (재구매 알림, T09-03) =====

    async function loadRepurchase() {
        const list = $('repurchase-list');
        const count = $('repurchase-count');
        try {
            const res = await window.api.get('/api/v1/repurchase-reminders', { silent: true });
            count.textContent = res.totalCount > res.content.length
                ? `총 ${formatNumber(res.totalCount)}곳 중 ${formatNumber(res.content.length)}곳`
                : `${formatNumber(res.totalCount)}곳`;
            if (res.content.length === 0) {
                showListMessage(list, '이번 주에 재구매 예상일이 다가온 미용실이 없습니다.');
                return;
            }
            list.replaceChildren(...res.content.map(repurchaseItem));
        } catch (e) {
            count.textContent = '';
            showListMessage(list, '재구매 알림을 불러오지 못했습니다.');
        }
    }

    /** 남은 날 → [표시 글자, data-due] — 음수는 지남, 0 은 오늘, 양수는 n일 후 */
    function dueLabel(daysUntil) {
        const n = Number(daysUntil);
        if (n < 0) {
            return [`${formatNumber(-n)}일 지남`, 'overdue'];
        }
        if (n === 0) {
            return ['오늘', 'today'];
        }
        return [`${formatNumber(n)}일 후`, 'soon'];
    }

    /** 한 줄: 상호(링크) · 남은 날 · 매장 전화 / 평균 주기 · 구매 횟수 · 마지막 구매 · 예상일 · 주 구매 상품 */
    function repurchaseItem(r) {
        const li = el('li', 'repurchase-item');
        const head = el('div', 'repurchase-head');
        const name = el('a', 'repurchase-name', r.salonName);
        name.href = '/sales-orders?customerId=' + encodeURIComponent(r.customerId);
        name.title = `${r.customerCode} — 이 거래처의 판매 목록 보기`;
        const [dueText, due] = dueLabel(r.daysUntil);
        const badge = el('span', 'repurchase-due', dueText);
        badge.dataset.due = due;
        head.append(name, badge);
        if (r.salonTel) {
            head.append(el('span', 'repurchase-tel', `☎ ${r.salonTel}`));
        }
        const meta = [
            `평균 ${formatNumber(r.avgIntervalDays)}일 주기`,
            `${formatNumber(r.purchaseCount)}회 구매`,
            `마지막 ${monthDay(r.lastOrderDate)}`,
            `예상 ${monthDay(r.expectedDate)}`
        ];
        if (r.mainProductName) {
            meta.push(`주 구매: ${r.mainProductName}`);
        }
        li.append(head, el('div', 'repurchase-meta', meta.join(' · ')));
        return li;
    }

    // ===== 서버 상태 (T00-06) =====

    const statusElement = $('server-status');
    const statusText = $('server-status-text');
    const statusRefresh = $('server-status-refresh');

    /** 상태 표시를 바꾼다. state: checking | up | down (색은 CSS 의 data-state 규칙) */
    function renderStatus(state, text) {
        statusElement.dataset.state = state;
        statusText.textContent = text;
    }

    async function checkServer() {
        renderStatus('checking', '확인 중…');
        statusRefresh.disabled = true;
        try {
            const health = await window.api.get('/actuator/health', { silent: true });
            renderStatus(health && health.status === 'UP' ? 'up' : 'down', health && health.status === 'UP' ? '정상' : '점검 필요');
        } catch (error) {
            // 503(DOWN)은 서버가 상태를 알려 준 것이고, status 0 은 서버 자체에 연결하지 못한 것이다
            renderStatus('down', error.status === 0 ? '연결 실패' : '점검 필요 (DB 또는 Redis 연결 확인)');
        } finally {
            statusRefresh.disabled = false;
        }
    }

    // ===== 전체 불러오기 =====

    async function loadAll() {
        const refresh = $('dash-refresh');
        refresh.disabled = true;
        try {
            // 일별 차트는 서버 기준일이 필요해 요약 뒤에, 나머지는 동시에
            const daily = loadSummary().then(loadDaily);
            await Promise.allSettled([
                daily,
                loadTop('product', 'top-products', '이번 달 확정한 판매가 없습니다.'),
                loadTop('customer', 'top-customers', '이번 달 확정한 판매가 없습니다.'),
                loadLowStock(),
                loadRepurchase(),
                checkServer()
            ]);
        } finally {
            refresh.disabled = false;
        }
    }

    $('dash-refresh').addEventListener('click', loadAll);
    statusRefresh.addEventListener('click', checkServer);
    loadAll();
})(window, document);
