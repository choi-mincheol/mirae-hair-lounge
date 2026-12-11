/*
 * 상품 관리 화면 스크립트 — T03-04 (설계: docs/menus/M03-product.md 0·1장, API: 3.2)
 *
 * - 목록: GET /api/v1/products (검색어·카테고리·상태, 페이지) → 상품 단위로 그리고, 옵션 있는 상품은 [▶] 로 펼친다
 * - 등록: POST /api/v1/products — 옵션 없음(가격 한 줄) 또는 옵션 있음(옵션 행 여러 개)
 * - 상품 수정(공통 정보): PUT /api/v1/products/{id}
 * - 판매중지/재개: 상품 전체 PATCH /api/v1/products/{id}, 옵션 하나 PATCH /api/v1/products/{id}/skus/{skuId}
 * - 옵션 추가·수정·삭제: POST·PUT·DELETE /api/v1/products/{id}/skus[/{skuId}]
 *   옵션 없는 상품에 처음 옵션을 추가하면 지금 옵션에 먼저 이름을 붙인다(PUT) — 서버 규칙: 옵션 2개 이상이면 모두 옵션명 필요
 * - 관리 버튼·대화상자는 관리자에게만 그려진다(템플릿). 매입가 칸은 API 응답에 매입가가 있을 때만(관리자) 보인다
 * - [CSV 다운로드] (T09-04b): 지금 조회된 조건(state)으로 POST /api/v1/product-exports — 사유 대화상자는 common/download.js.
 *   옵션 1개 = 1줄, 매입가는 서버가 관리자 파일에만 넣는다
 *
 * 보안: 문구는 모두 textContent / createElement (innerHTML 금지). 실제 권한 통제는 서버가 한다.
 */
(function (window, document) {
    'use strict';

    const { el, button, showError, clearError, formatNumber, intValue, emptyRow, bindDialogClose } = window.ui;
    const $ = (id) => document.getElementById(id);

    const UNIT_LABEL = { EA: '개', BOTTLE: '병', BOX: '박스', SET: '세트' };
    const PRODUCT_CODE_PATTERN = /^[A-Z0-9-]{3,16}$/;
    const MAX_PRICE = 99999999;
    const MAX_SAFETY = 99999;

    /** 관리자 화면인가 — 관리 대화상자는 관리자에게만 그려진다 (실제 권한은 서버가 검사) */
    const isAdmin = !!$('product-dialog');

    /** 검색 조건·페이지 */
    const state = { page: 0, size: 20, keyword: '', categoryId: '', status: '' };
    /** 카테고리 전체 (사용 안 함 포함) */
    let categories = [];
    /** 펼쳐 둔 상품 ID */
    const expanded = new Set();
    /** 매입가 칸 표시 여부 (응답에 매입가가 있으면 관리자) */
    let showPurchase = false;
    /** 마지막으로 받은 목록 페이지 (펼치기·접기는 다시 조회하지 않고 이것으로 다시 그린다) */
    let lastPage = null;
    /** 대화상자에서 다루는 대상 */
    let productDialog = { mode: 'create', product: null };
    let skuDialog = { mode: 'add', product: null, sku: null, needsCurrentName: false };

    // ===== 상품·옵션 판단 도구 =====

    /** 옵션이 있는 상품인가 (기본 옵션 하나뿐이면 옵션 없는 상품) */
    function hasOptions(product) {
        return product.skus.length > 1 || (product.skus.length === 1 && product.skus[0].optionName != null);
    }

    /** 옵션 없는 상품의 기본 옵션 (없으면 null) */
    function defaultSku(product) {
        return product.skus.length === 1 && product.skus[0].optionName == null ? product.skus[0] : null;
    }

    /** 값 범위 표시 — 같으면 "9,000", 다르면 "9,000 ~ 9,500" */
    function range(values) {
        const nums = values.filter((v) => v !== null && v !== undefined).map(Number);
        if (nums.length === 0) {
            return '-';
        }
        const min = Math.min(...nums);
        const max = Math.max(...nums);
        return min === max ? formatNumber(min) : `${formatNumber(min)} ~ ${formatNumber(max)}`;
    }

    /** 상품의 판매 상태 태그 — 모두 판매중 / 모두 중지 / 일부 중지 */
    function productStatusTag(product) {
        const stopped = product.skus.filter((s) => s.status === 'STOPPED').length;
        if (stopped === 0) {
            return el('span', 'tag tag-success', '판매중');
        }
        if (stopped === product.skus.length) {
            return el('span', 'tag tag-muted', '판매중지');
        }
        return el('span', 'tag tag-warning', `일부 중지 (${stopped})`);
    }

    function skuStatusTag(sku) {
        return sku.status === 'STOPPED' ? el('span', 'tag tag-muted', '판매중지') : el('span', 'tag tag-success', '판매중');
    }

    function columnCount() {
        return 8 + (showPurchase ? 1 : 0) + (isAdmin ? 1 : 0);
    }

    function categoryLabel(category) {
        return category.active ? category.categoryName : `${category.categoryName} (사용 안 함)`;
    }

    // ===== 목록 =====

    async function loadCategories() {
        try {
            categories = await window.api.get('/api/v1/product-categories', { silent: true });
        } catch (e) {
            categories = [];
        }
        const select = $('search-category');
        const keep = select.value;
        select.replaceChildren(new Option('전체', ''), ...categories.map((c) => new Option(categoryLabel(c), String(c.categoryId))));
        select.value = keep;
    }

    async function load() {
        try {
            const page = await window.api.get('/api/v1/products', {
                query: { keyword: state.keyword, categoryId: state.categoryId, status: state.status, page: state.page, size: state.size }
            });
            // 마지막 페이지의 상품을 삭제해 현재 페이지가 비면 앞 페이지로
            if (page.content.length === 0 && state.page > 0 && page.totalPages > 0) {
                state.page = page.totalPages - 1;
                return load();
            }
            showPurchase = page.content.some((p) => p.skus.some((s) => s.purchasePrice !== undefined));
            document.querySelectorAll('[data-col="purchase"]').forEach((th) => { th.hidden = !showPurchase; });
            lastPage = page;
            renderRows(page);
            renderPagination(page);
        } catch (e) {
            $('product-rows').replaceChildren(emptyRow('목록을 불러오지 못했습니다.', columnCount()));
        }
    }

    function renderRows(page) {
        const tbody = $('product-rows');
        if (page.content.length === 0) {
            tbody.replaceChildren(emptyRow('조건에 맞는 상품이 없습니다.', columnCount()));
            return;
        }
        const rows = [];
        page.content.forEach((product) => {
            rows.push(productRow(product));
            if (hasOptions(product) && expanded.has(product.productId)) {
                product.skus.forEach((sku) => rows.push(optionRow(product, sku)));
            }
        });
        tbody.replaceChildren(...rows);
    }

    function productRow(product) {
        const tr = el('tr', 'product-row');
        const options = hasOptions(product);
        const single = defaultSku(product);

        const toggleCell = el('td', 'col-toggle');
        if (options) {
            const open = expanded.has(product.productId);
            const toggle = button(open ? '▼' : '▶', 'btn-ghost btn-icon', () => {
                if (expanded.has(product.productId)) {
                    expanded.delete(product.productId);
                } else {
                    expanded.add(product.productId);
                }
                renderRows(lastPage);
            });
            toggle.setAttribute('aria-expanded', String(open));
            toggle.setAttribute('aria-label', `${product.productName} 옵션 ${open ? '접기' : '펼치기'}`);
            toggleCell.appendChild(toggle);
        }
        tr.appendChild(toggleCell);
        tr.appendChild(el('td', 'col-code', product.productCode));

        const nameCell = el('td', 'col-name', product.productName);
        if (options) {
            nameCell.appendChild(el('span', 'tag tag-info', `옵션 ${product.skus.length}`));
        }
        tr.appendChild(nameCell);
        tr.appendChild(el('td', null, product.categoryName));
        tr.appendChild(el('td', 'col-muted', [product.brand, product.spec].filter(Boolean).join(' · ') || '-'));
        if (showPurchase) {
            tr.appendChild(el('td', 'col-num', range(product.skus.map((s) => s.purchasePrice))));
        }
        tr.appendChild(el('td', 'col-num', range(product.skus.map((s) => s.salePrice))));
        tr.appendChild(el('td', 'col-num', single ? formatNumber(single.safetyStock) : '-'));
        const statusCell = el('td');
        statusCell.appendChild(productStatusTag(product));
        tr.appendChild(statusCell);

        if (isAdmin) {
            const actions = el('td', 'col-actions');
            const allStopped = product.skus.every((s) => s.status === 'STOPPED');
            actions.appendChild(button('수정', 'btn-secondary', () => openEditProduct(product)));
            if (single) {
                actions.appendChild(button('가격 수정', 'btn-secondary', () => openEditSku(product, single)));
            }
            actions.appendChild(button('옵션 추가', 'btn-secondary', () => openAddSku(product)));
            actions.appendChild(button(allStopped ? '판매 재개' : (options ? '전체 중지' : '판매중지'), 'btn-ghost',
                () => changeProductStatus(product, allStopped ? 'ON_SALE' : 'STOPPED')));
            actions.appendChild(button('삭제', 'btn-ghost btn-danger-text', () => deleteProduct(product)));
            tr.appendChild(actions);
        }
        return tr;
    }

    function optionRow(product, sku) {
        const tr = el('tr', 'option-row');
        tr.appendChild(el('td', 'col-toggle'));
        tr.appendChild(el('td', 'col-code col-muted', sku.skuCode));
        tr.appendChild(el('td', 'col-option', '└ ' + sku.optionName));
        tr.appendChild(el('td'));
        tr.appendChild(el('td'));
        if (showPurchase) {
            tr.appendChild(el('td', 'col-num', formatNumber(sku.purchasePrice)));
        }
        tr.appendChild(el('td', 'col-num', formatNumber(sku.salePrice)));
        tr.appendChild(el('td', 'col-num', formatNumber(sku.safetyStock)));
        const statusCell = el('td');
        statusCell.appendChild(skuStatusTag(sku));
        tr.appendChild(statusCell);
        if (isAdmin) {
            const actions = el('td', 'col-actions');
            actions.appendChild(button('수정', 'btn-secondary', () => openEditSku(product, sku)));
            actions.appendChild(button(sku.status === 'STOPPED' ? '판매 재개' : '판매중지', 'btn-ghost',
                () => changeSkuStatus(product, sku, sku.status === 'STOPPED' ? 'ON_SALE' : 'STOPPED')));
            actions.appendChild(button('삭제', 'btn-ghost btn-danger-text', () => deleteSku(product, sku)));
            tr.appendChild(actions);
        }
        return tr;
    }

    function renderPagination(page) {
        const current = page.totalPages === 0 ? 0 : page.page + 1;
        $('product-page-info').textContent = `${current} / ${page.totalPages} 페이지 · 총 ${page.totalElements}개 상품`;
        $('page-prev').disabled = page.page <= 0;
        $('page-next').disabled = page.page + 1 >= page.totalPages;
    }

    function applySearchForm() {
        state.keyword = $('search-keyword').value.trim();
        state.categoryId = $('search-category').value;
        state.status = $('search-status').value;
        state.page = 0;
    }

    // ===== 입력값 도구 =====

    /**
     * 숫자 입력 칸 → 정수. 비었으면 fallback, 범위 밖·정수 아님이면 오류 문구를 errors 에 담고 null.
     */
    function readInt(input, label, max, errors, fallback) {
        const value = intValue(input);
        if (value === null) {
            if (fallback === undefined) {
                errors.push(`${label}을(를) 입력해 주세요.`);
                return null;
            }
            return fallback;
        }
        if (Number.isNaN(value) || value < 0 || value > max) {
            errors.push(`${label}은(는) 0 ~ ${formatNumber(max)} 사이의 정수로 입력해 주세요.`);
            return null;
        }
        return value;
    }

    function clientError(box, messages) {
        showError(box, { detail: '입력값을 확인해 주세요.', errors: messages.map((reason) => ({ reason })) });
    }

    function fillCategorySelect(select, currentId) {
        const usable = categories.filter((c) => c.active || c.categoryId === currentId);
        select.replaceChildren(...usable.map((c) => new Option(categoryLabel(c), String(c.categoryId))));
        if (currentId) {
            select.value = String(currentId);
        }
    }

    // ===== 상품 등록 · 수정 =====

    function optionEditorRow(values) {
        const tr = el('tr');
        const input = (cls, type, max, value, placeholder) => {
            const i = el('input', 'input ' + cls);
            i.type = type;
            if (type === 'number') {
                i.min = '0';
                i.max = String(max);
                i.step = '1';
                i.inputMode = 'numeric';
            } else {
                i.maxLength = max;
            }
            if (value !== undefined && value !== null) {
                i.value = String(value);
            }
            if (placeholder) {
                i.placeholder = placeholder;
            }
            const td = el('td');
            td.appendChild(i);
            return td;
        };
        tr.appendChild(input('opt-name', 'text', 50, values?.optionName, '예: 6N'));
        tr.appendChild(input('opt-purchase', 'number', MAX_PRICE, values?.purchasePrice));
        tr.appendChild(input('opt-sale', 'number', MAX_PRICE, values?.salePrice));
        tr.appendChild(input('opt-safety', 'number', MAX_SAFETY, values?.safetyStock));
        const remove = el('td');
        remove.appendChild(button('삭제', 'btn-ghost', () => {
            if ($('option-rows').children.length > 1) {
                tr.remove();
            }
        }));
        tr.appendChild(remove);
        return tr;
    }

    function setOptionMode(on) {
        $('product-has-options').checked = on;
        $('single-price').hidden = on;
        $('option-editor').hidden = !on;
        if (on && $('option-rows').children.length === 0) {
            // 옵션 없음 칸에 적어 둔 가격을 첫 두 줄에 옮겨 준다
            const prices = { purchasePrice: $('single-purchase').value, salePrice: $('single-sale').value, safetyStock: $('single-safety').value };
            $('option-rows').replaceChildren(optionEditorRow(prices), optionEditorRow(prices));
        }
    }

    function openCreateProduct() {
        productDialog = { mode: 'create', product: null };
        $('product-form').reset();
        $('option-rows').replaceChildren();
        setOptionMode(false);
        // 사용 중인 카테고리만 고를 수 있다. 검색 필터에 고른 카테고리가 사용 중이면 그것을 미리 선택
        fillCategorySelect($('product-category'), null);
        if (categories.some((c) => c.active && String(c.categoryId) === state.categoryId)) {
            $('product-category').value = state.categoryId;
        }
        $('product-dialog-title').textContent = '상품 등록';
        $('product-submit').textContent = '등록';
        $('product-code-field').hidden = false;
        $('product-code-view').hidden = true;
        $('product-sku-section').hidden = false;
        clearError($('product-error'));
        $('product-submit').disabled = false;
        $('product-dialog').showModal();
        $('product-name').focus();
    }

    function openEditProduct(product) {
        productDialog = { mode: 'edit', product };
        $('product-form').reset();
        fillCategorySelect($('product-category'), product.categoryId);
        $('product-dialog-title').textContent = '상품 수정';
        $('product-submit').textContent = '저장';
        $('product-code-field').hidden = true;
        $('product-code-view').hidden = false;
        $('product-code-text').textContent = product.productCode;
        $('product-sku-section').hidden = true;
        $('product-name').value = product.productName;
        $('product-brand').value = product.brand || '';
        $('product-spec').value = product.spec || '';
        $('product-unit').value = product.unit;
        $('product-memo').value = product.memo || '';
        clearError($('product-error'));
        $('product-submit').disabled = false;
        $('product-dialog').showModal();
        $('product-name').focus();
    }

    /** 상품 공통 정보 입력값 (등록·수정 공통) */
    function readProductFields(errors) {
        const categoryId = Number($('product-category').value);
        if (!categoryId) {
            errors.push('카테고리를 선택해 주세요. (사용 중인 카테고리가 없으면 카테고리 관리에서 먼저 등록하세요)');
        }
        const productName = $('product-name').value.trim();
        if (!productName) {
            errors.push('상품명을 입력해 주세요.');
        }
        return {
            categoryId,
            productName,
            brand: $('product-brand').value.trim() || null,
            spec: $('product-spec').value.trim() || null,
            unit: $('product-unit').value,
            memo: $('product-memo').value.trim() || null
        };
    }

    /** 등록할 옵션 목록 — 옵션 없음이면 이름 없는 1개 */
    function readSkus(errors) {
        if (!$('product-has-options').checked) {
            return [{
                optionName: null,
                purchasePrice: readInt($('single-purchase'), '매입가', MAX_PRICE, errors, 0),
                salePrice: readInt($('single-sale'), '판매가', MAX_PRICE, errors),
                safetyStock: readInt($('single-safety'), '안전재고', MAX_SAFETY, errors, 0)
            }];
        }
        const rows = Array.from($('option-rows').children);
        const names = new Set();
        return rows.map((tr, index) => {
            const label = `${index + 1}번째 옵션의 `;
            const optionName = tr.querySelector('.opt-name').value.trim();
            if (!optionName) {
                errors.push(`${index + 1}번째 옵션의 옵션명을 입력해 주세요.`);
            } else if (names.has(optionName.toLowerCase())) {
                errors.push(`옵션명 "${optionName}" 이(가) 두 번 있습니다. (대소문자는 같은 이름으로 봅니다)`);
            }
            names.add(optionName.toLowerCase());
            return {
                optionName,
                purchasePrice: readInt(tr.querySelector('.opt-purchase'), label + '매입가', MAX_PRICE, errors, 0),
                salePrice: readInt(tr.querySelector('.opt-sale'), label + '판매가', MAX_PRICE, errors),
                safetyStock: readInt(tr.querySelector('.opt-safety'), label + '안전재고', MAX_SAFETY, errors, 0)
            };
        });
    }

    async function submitProduct(event) {
        event.preventDefault();
        const box = $('product-error');
        clearError(box);
        const errors = [];
        const body = readProductFields(errors);
        let productCode = null;
        if (productDialog.mode === 'create') {
            productCode = $('product-code').value.trim().toUpperCase() || null;
            if (productCode && !PRODUCT_CODE_PATTERN.test(productCode)) {
                errors.push('상품코드는 영문 대문자·숫자·하이픈 3~16자로 입력하거나 비워 두세요.');
            }
            body.skus = readSkus(errors);
            body.productCode = productCode;
        }
        if (errors.length) {
            clientError(box, errors);
            return;
        }

        $('product-submit').disabled = true;
        try {
            if (productDialog.mode === 'create') {
                const created = await window.api.post('/api/v1/products', body, { silent: true });
                if (hasOptions(created)) {
                    expanded.add(created.productId);
                }
                window.notify?.success(`${created.productCode} ${created.productName} 상품을 등록했습니다.`);
            } else {
                await window.api.put(`/api/v1/products/${encodeURIComponent(productDialog.product.productId)}`, body, { silent: true });
                window.notify?.success('상품 정보를 저장했습니다.');
            }
            $('product-dialog').close();
            await loadCategories();
            load();
        } catch (e) {
            showError(box, e);
            $('product-submit').disabled = false;
        }
    }

    function applySamePrice() {
        const rows = Array.from($('option-rows').children);
        if (rows.length < 2) {
            return;
        }
        const first = rows[0];
        rows.slice(1).forEach((tr) => {
            ['.opt-purchase', '.opt-sale', '.opt-safety'].forEach((cls) => {
                tr.querySelector(cls).value = first.querySelector(cls).value;
            });
        });
        window.notify?.info('첫 줄의 매입가·판매가·안전재고를 모든 옵션에 적용했습니다.');
    }

    // ===== 옵션 추가 · 수정 =====

    function openSkuDialog(title, product) {
        $('sku-form').reset();
        $('sku-dialog-title').textContent = title;
        $('sku-product-text').textContent = `${product.productCode} ${product.productName}`;
        clearError($('sku-error'));
        $('sku-submit').disabled = false;
    }

    function openAddSku(product) {
        const current = defaultSku(product);
        skuDialog = { mode: 'add', product, sku: null, needsCurrentName: !!current };
        openSkuDialog('옵션 추가', product);
        $('sku-current-name-field').hidden = !current;
        $('sku-name-label').textContent = current ? '새 옵션의 이름' : '옵션명';
        $('sku-name-hint').hidden = true;
        $('sku-code-view').hidden = true;
        $('sku-sort-field').hidden = true;
        $('sku-dialog').showModal();
        (current ? $('sku-current-name') : $('sku-name')).focus();
    }

    function openEditSku(product, sku) {
        const onlyOne = product.skus.length === 1;
        skuDialog = { mode: 'edit', product, sku, needsCurrentName: false };
        openSkuDialog(sku.optionName == null ? '가격 수정' : '옵션 수정', product);
        $('sku-current-name-field').hidden = true;
        $('sku-name-label').textContent = onlyOne ? '옵션명 (선택)' : '옵션명';
        $('sku-name-hint').hidden = !onlyOne;
        $('sku-code-view').hidden = false;
        $('sku-code-text').textContent = sku.skuCode;
        $('sku-sort-field').hidden = onlyOne;
        $('sku-name').value = sku.optionName || '';
        $('sku-purchase').value = sku.purchasePrice ?? '';
        $('sku-sale').value = sku.salePrice;
        $('sku-safety').value = sku.safetyStock;
        $('sku-sort').value = sku.sortOrder;
        $('sku-dialog').showModal();
        $('sku-sale').focus();
    }

    async function submitSku(event) {
        event.preventDefault();
        const box = $('sku-error');
        clearError(box);
        const errors = [];
        const { mode, product, sku } = skuDialog;
        const optionName = $('sku-name').value.trim() || null;
        const currentName = $('sku-current-name').value.trim() || null;
        const values = {
            purchasePrice: readInt($('sku-purchase'), '매입가', MAX_PRICE, errors, 0),
            salePrice: readInt($('sku-sale'), '판매가', MAX_PRICE, errors),
            safetyStock: readInt($('sku-safety'), '안전재고', MAX_SAFETY, errors, 0)
        };
        if (mode === 'add' && !optionName) {
            errors.push('옵션명을 입력해 주세요.');
        }
        if (mode === 'edit' && !optionName && product.skus.length > 1) {
            errors.push('옵션이 2개 이상인 상품은 옵션명을 비울 수 없습니다.');
        }
        if (skuDialog.needsCurrentName) {
            if (!currentName) {
                errors.push('지금 옵션의 이름을 입력해 주세요.');
            } else if (optionName && currentName.toLowerCase() === optionName.toLowerCase()) {
                errors.push('지금 옵션과 새 옵션의 이름이 같습니다.');
            }
        }
        const sortOrder = mode === 'edit' ? readInt($('sku-sort'), '표시 순서', 9999, errors, sku.sortOrder) : null;
        if (errors.length) {
            clientError(box, errors);
            return;
        }

        const base = `/api/v1/products/${encodeURIComponent(product.productId)}/skus`;
        $('sku-submit').disabled = true;
        try {
            if (mode === 'add') {
                if (skuDialog.needsCurrentName) {
                    // 옵션 없는 상품 → 지금 옵션(기본 옵션)에 먼저 이름을 붙인다 (값은 그대로)
                    const current = defaultSku(product);
                    await window.api.put(`${base}/${encodeURIComponent(current.skuId)}`, {
                        optionName: currentName, purchasePrice: current.purchasePrice ?? 0, salePrice: current.salePrice,
                        safetyStock: current.safetyStock, sortOrder: current.sortOrder
                    }, { silent: true });
                    skuDialog.needsCurrentName = false; // 다시 저장해도 이름 붙이기를 반복하지 않게
                }
                await window.api.post(base, { optionName, ...values }, { silent: true });
                expanded.add(product.productId);
                window.notify?.success(`옵션 "${optionName}" 을(를) 추가했습니다.`);
            } else {
                await window.api.put(`${base}/${encodeURIComponent(sku.skuId)}`, { optionName, ...values, sortOrder }, { silent: true });
                window.notify?.success('저장했습니다.');
            }
            $('sku-dialog').close();
            load();
        } catch (e) {
            showError(box, e);
            $('sku-submit').disabled = false;
            if (mode === 'add' && !skuDialog.needsCurrentName) {
                load(); // 이름 붙이기는 성공했을 수 있으므로 목록을 맞춘다
            }
        }
    }

    // ===== 판매중지 · 삭제 =====

    async function changeProductStatus(product, status) {
        if (status === 'STOPPED' && !window.confirm(`${product.productCode} ${product.productName} 의 모든 옵션을 판매중지할까요?\n`
            + '판매중지한 옵션은 판매 등록에서 고를 수 없습니다.')) {
            return;
        }
        try {
            await window.api.patch(`/api/v1/products/${encodeURIComponent(product.productId)}`, { status });
            window.notify?.success(status === 'STOPPED' ? '판매중지했습니다.' : '판매를 재개했습니다.');
            load();
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다
        }
    }

    async function changeSkuStatus(product, sku, status) {
        try {
            await window.api.patch(`/api/v1/products/${encodeURIComponent(product.productId)}/skus/${encodeURIComponent(sku.skuId)}`,
                { status });
            window.notify?.success(`옵션 "${sku.optionName}" 을(를) ${status === 'STOPPED' ? '판매중지' : '판매 재개'}했습니다.`);
            load();
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다
        }
    }

    async function deleteProduct(product) {
        const options = hasOptions(product) ? ` 과(와) 옵션 ${product.skus.length}개` : '';
        if (!window.confirm(`${product.productCode} ${product.productName}${options}를 삭제할까요?\n`
            + '삭제한 상품은 목록에서 사라지며, 상품코드는 다시 쓰지 않습니다.')) {
            return;
        }
        try {
            await window.api.delete(`/api/v1/products/${encodeURIComponent(product.productId)}`);
            expanded.delete(product.productId);
            window.notify?.success('상품을 삭제했습니다.');
            await loadCategories();
            load();
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다
        }
    }

    async function deleteSku(product, sku) {
        if (product.skus.length <= 1) {
            window.notify?.info('마지막 옵션은 옵션만 삭제할 수 없습니다. 상품을 삭제해 주세요.');
            return;
        }
        if (!window.confirm(`옵션 "${sku.optionName}" (${sku.skuCode}) 을(를) 삭제할까요?`)) {
            return;
        }
        try {
            await window.api.delete(`/api/v1/products/${encodeURIComponent(product.productId)}/skus/${encodeURIComponent(sku.skuId)}`);
            window.notify?.success('옵션을 삭제했습니다.');
            load();
        } catch (e) {
            // api.js 가 공통 알림으로 오류를 보여 준다 (예: 마지막 옵션 409)
        }
    }

    // ===== CSV 다운로드 (T09-04b) =====

    function openExport() {
        window.exporter.open({
            title: '상품 목록 CSV 다운로드',
            description: '지금 조회된 조건으로 옵션 1개를 1줄로 내려받습니다 (최대 2만 줄, 상품 메모 제외).'
                + (isAdmin ? ' 관리자 파일에는 매입가가 들어갑니다.' : ''),
            url: '/api/v1/product-exports',
            body: () => ({
                keyword: state.keyword || null,
                categoryId: state.categoryId ? Number(state.categoryId) : null,
                status: state.status || null
            })
        });
    }

    // ===== 이벤트 연결 =====

    $('product-export').addEventListener('click', openExport);
    $('product-search').addEventListener('submit', (event) => {
        event.preventDefault();
        applySearchForm();
        load();
    });
    $('search-reset').addEventListener('click', () => {
        $('product-search').reset();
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

    if (isAdmin) {
        $('product-create-open').addEventListener('click', openCreateProduct);
        $('product-form').addEventListener('submit', submitProduct);
        $('product-has-options').addEventListener('change', (event) => setOptionMode(event.target.checked));
        $('option-add-row').addEventListener('click', () => {
            if ($('option-rows').children.length >= 100) {
                window.notify?.info('옵션은 최대 100개까지 등록할 수 있습니다.');
                return;
            }
            const row = optionEditorRow();
            $('option-rows').appendChild(row);
            row.querySelector('.opt-name').focus();
        });
        $('option-same-price').addEventListener('click', applySamePrice);
        $('sku-form').addEventListener('submit', submitSku);
        bindDialogClose();
    }

    // ===== 시작 =====

    (async function init() {
        await loadCategories();
        load();
    })();
})(window, document);
