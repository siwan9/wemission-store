const cart = new Map();
const confirmedShortages = new Set();
const orderForm = document.querySelector('.order-form');
const cartItems = document.querySelector('.cart-items');
const cartEmpty = document.querySelector('.cart-empty');
const cartAvailability = document.querySelector('.cart-availability');
const orderButton = document.querySelector('.place-order-button');
const shortcut = document.querySelector('.cart-shortcut');
const registerPage = document.querySelector('.register-page');
const acceptingOrders = registerPage.dataset.acceptingOrders === 'true';
const editBanner = document.querySelector('.cart-edit-banner');
const editDifference = document.querySelector('.cart-edit-difference');
const cartHelp = document.querySelector('.cart-help');
const paymentField = document.querySelector('.cart-payment-method');
const immediatePickupField = document.querySelector('.cart-immediate-pickup');
const immediatePickupCheckbox = immediatePickupField.querySelector('input');
const memoToggle = document.querySelector('.cart-memo-toggle');
const memoPanel = document.querySelector('.cart-memo-panel');
const memoInput = memoPanel.querySelector('textarea');
memoToggle.addEventListener('click', () => {
    memoPanel.hidden = !memoPanel.hidden;
    memoToggle.setAttribute('aria-expanded', String(!memoPanel.hidden));
    if (!memoPanel.hidden) memoInput.focus();
});
memoInput.addEventListener('input', () => memoToggle.classList.toggle('has-memo', Boolean(memoInput.value.trim())));
let immediatePickupPreferred = localStorage.getItem('immediatePickupPreferred') === 'true';
immediatePickupCheckbox.addEventListener('change', () => {
    immediatePickupPreferred = immediatePickupCheckbox.checked;
    localStorage.setItem('immediatePickupPreferred', String(immediatePickupPreferred));
});
const historyPanel = document.querySelector('.register-history');
const historyOpenButton = document.querySelector('.register-history-open');
const historyCloseButton = document.querySelector('.register-history-close');
const historyBackdrop = document.querySelector('.register-history-backdrop');
const compactRegister = window.matchMedia('(max-width: 799px)');
const placeAction = orderForm.action;
const placeHelp = cartHelp.textContent;
const editToggle = document.querySelector('.pos-edit-toggle');
const swapToggle = document.querySelector('.pos-swap-toggle');
const inlinePanel = document.querySelector('.pos-edit-panel');
const inlineMenuForm = document.querySelector('.pos-inline-menu-form');
const inlineOptionForm = document.querySelector('.pos-inline-option-form');
const inlineMenuCreateAction = inlineMenuForm.action;
const inlineOptionCreateAction = inlineOptionForm.action;
let editMode = false;
let swapMode = false;
let swapFirst = null;
let swapPending = false;
let editingOrder = null;
let savedCart = null;
let savedMemo = null;
let selectedCartKey = null;
let menuSearchQuery = '';
let menuSearchOpen = false;
let optionPageIndex = 0;
const formatWon = amount => amount.toLocaleString('ko-KR') + '원';
const normalizeMenuSearchText = value => value.normalize('NFKC').replace(/\s+/g, '').toLocaleLowerCase('ko-KR');
let selectedCategoryId = document.querySelector('.register-category[data-empty="false"]')?.dataset.categoryId
    || document.querySelector('.register-category')?.dataset.categoryId;

function selectCategory(id, panel = document.querySelector('.register-menu-panel')) {
    const buttons = [...panel.querySelectorAll('.register-category')];
    if (!buttons.some(button => button.dataset.categoryId === id)) {
        id = (editMode ? buttons[0] : buttons.find(button => button.dataset.empty === 'false') || buttons[0])
            ?.dataset.categoryId;
    }
    selectedCategoryId = id;
    buttons.forEach(button => {
        const selected = button.dataset.categoryId === id;
        button.classList.toggle('is-selected', selected);
        button.setAttribute('aria-pressed', String(selected));
    });
    const activeButton = buttons.find(button => button.dataset.categoryId === id);
    if (activeButton && !menuSearchOpen) {
        const tabs = activeButton.parentElement;
        const tabBounds = tabs.getBoundingClientRect();
        const buttonBounds = activeButton.getBoundingClientRect();
        tabs.scrollBy({
            left: buttonBounds.left - tabBounds.left - (tabBounds.width - buttonBounds.width) / 2,
            behavior: 'smooth'
        });
    }
    if (!menuSearchOpen) panel.querySelectorAll('.register-menu-group').forEach(group => {
        group.hidden = group.dataset.categoryId !== id;
    });
}

function setMenuSearchOpen(open, panel = document.querySelector('.register-menu-panel')) {
    menuSearchOpen = open;
    if (!open) menuSearchQuery = '';
    applyMenuSearch(panel);
    if (open) panel.querySelector('#menu-search').focus();
    else panel.querySelector('.register-menu-search-open').focus();
}

function applyMenuSearch(panel = document.querySelector('.register-menu-panel')) {
    panel.classList.toggle('is-searching', menuSearchOpen);
    const query = normalizeMenuSearchText(menuSearchQuery);
    const input = panel.querySelector('#menu-search');
    if (input.value !== menuSearchQuery) input.value = menuSearchQuery;
    let visibleCount = 0;
    panel.querySelectorAll('.register-menu-group').forEach(group => {
        let groupCount = 0;
        group.querySelectorAll('.register-menu-item').forEach(menu => {
            const name = normalizeMenuSearchText(menu.dataset.menuName);
            const matches = !query || name.includes(query);
            menu.closest('.pos-menu-card').hidden = !matches;
            if (matches) groupCount++;
        });
        group.hidden = menuSearchOpen
            ? Boolean(query) && groupCount === 0
            : group.dataset.categoryId !== selectedCategoryId;
        visibleCount += groupCount;
    });
    const result = panel.querySelector('.register-menu-search-result');
    result.hidden = !query || !menuSearchOpen;
    result.textContent = visibleCount === 0 ? '검색 결과가 없습니다.' : `${visibleCount}개 메뉴를 찾았습니다.`;
    panel.querySelector('.register-menu-search-clear').hidden = !query;
    panel.querySelector('.register-categories').hidden = menuSearchOpen
        || !panel.querySelector('.register-category');
    panel.querySelector('.register-menu-search').hidden = !menuSearchOpen;
    const openButton = panel.querySelector('.register-menu-search-open');
    openButton.hidden = menuSearchOpen;
    openButton.setAttribute('aria-expanded', String(menuSearchOpen));
    const empty = panel.querySelector('.register-menu-empty');
    if (empty) empty.hidden = Boolean(query);
}

function updateOptionPagination(panel = document.querySelector('.register-menu-panel')) {
    const list = panel.querySelector('.pos-option-list');
    const create = list.querySelector('.pos-option-create');
    create.hidden = !editMode || swapMode;
    const options = [...list.querySelectorAll('.pos-option-tile, .pos-option-create')]
        .filter(option => option !== create || (editMode && !swapMode));
    const visibleOption = options.find(option => !option.hidden) || options[0];
    const tileWidth = visibleOption?.getBoundingClientRect().width || 132;
    const gap = parseFloat(getComputedStyle(list).gap) || 0;
    const perPage = Math.max(1, Math.floor((list.clientWidth + gap) / (tileWidth + gap)));
    const pageCount = Math.ceil(options.length / perPage);
    optionPageIndex = Math.min(optionPageIndex, Math.max(0, pageCount - 1));
    options.forEach((option, index) => {
        option.hidden = index < optionPageIndex * perPage || index >= (optionPageIndex + 1) * perPage;
    });
    panel.querySelector('.pos-option-page').textContent = pageCount
        ? `${optionPageIndex + 1}/${pageCount}` : '0/0';
    panel.querySelector('.pos-option-page-prev').disabled = optionPageIndex === 0;
    panel.querySelector('.pos-option-page-next').disabled = optionPageIndex >= pageCount - 1;
}

document.addEventListener('click', event => {
    const previous = event.target.closest('.pos-option-page-prev');
    const next = event.target.closest('.pos-option-page-next');
    if (!previous && !next) return;
    optionPageIndex += next ? 1 : -1;
    updateOptionPagination();
});

window.addEventListener('resize', () => updateOptionPagination());

document.addEventListener('input', event => {
    if (!event.target.matches('#menu-search')) return;
    menuSearchQuery = event.target.value;
    applyMenuSearch();
});

document.addEventListener('click', event => {
    if (event.target.closest('.register-menu-search-open')) {
        setMenuSearchOpen(true);
        return;
    }
    if (event.target.closest('.register-menu-search-back')) {
        setMenuSearchOpen(false);
        return;
    }
    if (!event.target.closest('.register-menu-search-clear')) return;
    menuSearchQuery = '';
    applyMenuSearch();
    document.querySelector('#menu-search').focus();
});

document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && menuSearchOpen
        && event.target.closest('.register-menu-search')) setMenuSearchOpen(false);
});

document.addEventListener('click', event => {
    const button = event.target.closest('.register-category');
    if (button) selectCategory(button.dataset.categoryId);
});

function setHistoryDrawer(open, restoreFocus = true) {
    document.body.classList.toggle('register-history-open', open);
    historyOpenButton.setAttribute('aria-expanded', String(open));
    if (open) {
        historyPanel.setAttribute('role', 'dialog');
        historyPanel.setAttribute('aria-modal', 'true');
        historyCloseButton.focus();
    } else {
        historyPanel.removeAttribute('role');
        historyPanel.removeAttribute('aria-modal');
        if (restoreFocus) historyOpenButton.focus();
    }
}

historyOpenButton.addEventListener('click', () => setHistoryDrawer(true));
historyCloseButton.addEventListener('click', () => setHistoryDrawer(false));
historyBackdrop.addEventListener('click', () => setHistoryDrawer(false));
compactRegister.addEventListener('change', () => setHistoryDrawer(false, false));
document.addEventListener('keydown', event => {
    if (!document.body.classList.contains('register-history-open')) return;
    if (event.key === 'Escape') {
        setHistoryDrawer(false);
        return;
    }
    if (event.key !== 'Tab') return;
    const focusable = [...historyPanel.querySelectorAll(
        'a[href], button:not([disabled]), summary, input:not([type="hidden"]), select')]
        .filter(element => element.getClientRects().length > 0);
    const first = focusable[0];
    const last = focusable.at(-1);
    if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
    }
});
const itemLabel = item => item.optionNames.length
    ? item.name + ' · ' + item.optionNames.join(', ') : item.name;

function sortedCartEntries() {
    const menuOrder = new Map([...document.querySelectorAll('.register-menu-item')]
        .map((menu, index) => [menu.dataset.menuId, index]));
    return [...cart].sort((left, right) =>
        (menuOrder.get(left[1].menuId) ?? Infinity) - (menuOrder.get(right[1].menuId) ?? Infinity));
}

function cartMenuQuantity(menuId) {
    return [...cart.values()].filter(item => item.menuId === menuId)
        .reduce((total, item) => total + item.quantity, 0);
}

function shortageMenuIds() {
    return [...new Set([...cart.values()].map(item => item.menuId))].filter(menuId => {
        const menu = document.querySelector(`.register-menu-item[data-menu-id="${menuId}"]`);
        return menu?.dataset.stockManaged === 'true'
            && cartMenuQuantity(menuId) > Number(menu.dataset.stockQuantity);
    });
}

function confirmStockShortage(menuId, nextQuantity) {
    const menu = document.querySelector(`.register-menu-item[data-menu-id="${menuId}"]`);
    if (menu?.dataset.stockManaged !== 'true'
        || nextQuantity <= Number(menu.dataset.stockQuantity)
        || confirmedShortages.has(menuId)) return true;
    if (!confirm('재고 개수가 부족합니다. 그래도 주문하시겠습니까?')) return false;
    confirmedShortages.add(menuId);
    return true;
}

function renderCart() {
    cartItems.replaceChildren();
    if (!cart.has(selectedCartKey)) selectedCartKey = cart.keys().next().value || null;
    let total = 0n;
    const sortedItems = sortedCartEntries();
    for (const [key, item] of sortedItems) {
        total += BigInt(item.price) * BigInt(item.quantity);
        const row = document.createElement('div');
        row.className = 'cart-row';
        row.classList.toggle('is-selected', key === selectedCartKey);
        row.tabIndex = 0;
        row.setAttribute('aria-label', `${itemLabel(item)} ${key === selectedCartKey ? '선택됨' : '선택'}`);
        row.addEventListener('click', event => {
            if (event.target.closest('button')) return;
            selectedCartKey = key;
            renderCart();
        });
        row.addEventListener('keydown', event => {
            if (event.target !== row || (event.key !== 'Enter' && event.key !== ' ')) return;
            event.preventDefault();
            selectedCartKey = key;
            renderCart();
            cartItems.querySelector('.cart-row.is-selected')?.focus();
        });
        const name = document.createElement('div');
        name.className = 'cart-item-name';
        const title = document.createElement('span');
        title.className = 'cart-item-title';
        title.textContent = item.name;
        name.append(title);
        if (item.optionNames.length) {
            const options = document.createElement('span');
            options.className = 'cart-item-options';
            options.textContent = item.optionNames.join(', ');
            name.append(options);
        }
        const quantity = document.createElement('div');
        quantity.className = 'cart-quantity-stepper';
        const decrease = document.createElement('button');
        decrease.type = 'button';
        decrease.textContent = '−';
        decrease.disabled = item.quantity === 1;
        decrease.setAttribute('aria-label', itemLabel(item) + ' 수량 줄이기');
        decrease.addEventListener('click', () => {
            item.quantity--;
            renderCart();
        });
        const count = document.createElement('output');
        count.textContent = item.quantity;
        count.setAttribute('aria-label', itemLabel(item) + ' 수량');
        const increase = document.createElement('button');
        increase.type = 'button';
        increase.textContent = '+';
        increase.disabled = item.quantity === 99;
        increase.setAttribute('aria-label', itemLabel(item) + ' 수량 늘리기');
        increase.addEventListener('click', () => {
            if (!confirmStockShortage(item.menuId, cartMenuQuantity(item.menuId) + 1)) return;
            item.quantity++;
            renderCart();
        });
        quantity.append(decrease, count, increase);
        const price = document.createElement('strong');
        price.textContent = formatWon(BigInt(item.price) * BigInt(item.quantity));
        const remove = document.createElement('button');
        remove.type = 'button';
        remove.className = 'cart-remove';
        remove.innerHTML = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 7h16M10 3h4l1 4H9l1-4ZM7 7l1 14h8l1-14M10 11v6m4-6v6"/></svg>';
        remove.setAttribute('aria-label', itemLabel(item) + ' 장바구니에서 삭제');
        remove.title = '삭제';
        remove.addEventListener('click', () => {
            cart.delete(key);
            renderCart();
        });
        row.append(name, quantity, price, remove);
        cartItems.append(row);
    }
    document.querySelector('#total').textContent = formatWon(total);
    const selectedItem = cart.get(selectedCartKey);
    document.querySelectorAll('.pos-option-tile').forEach(option => {
        const count = selectedItem?.optionIds.filter(id => id === option.dataset.optionId).length || 0;
        option.querySelector('.pos-option-add').disabled = !editMode && (!selectedItem || count >= 10);
        option.querySelector('.pos-option-remove').disabled = count === 0;
        const badge = option.querySelector('.pos-option-count');
        badge.hidden = count === 0;
        badge.textContent = count;
    });
    cartEmpty.hidden = cart.size > 0;
    const availableMenus = new Set([...document.querySelectorAll('.register-menu-item[data-menu-available="true"]')]
        .map(menu => menu.dataset.menuId));
    const availableOptions = new Set([...document.querySelectorAll('.register-shared-options [data-option-id]')]
        .map(option => option.dataset.optionId));
    const unavailableInCart = sortedItems.some(([, item]) =>
        !item.lineId && (!availableMenus.has(item.menuId)
            || item.optionIds.some(id => !availableOptions.has(id))));
    const unconfirmedStock = shortageMenuIds().some(menuId => !confirmedShortages.has(menuId));
    cartAvailability.hidden = !unavailableInCart && !unconfirmedStock;
    cartAvailability.textContent = unconfirmedStock
        ? '재고가 부족한 메뉴가 있습니다. 주문할 때 확인해주세요.'
        : '판매할 수 없는 메뉴나 삭제된 옵션을 선택 내역에서 제거해주세요.';
    orderButton.disabled = cart.size === 0 || unavailableInCart;
    immediatePickupCheckbox.disabled = Boolean(editingOrder);
    immediatePickupCheckbox.checked = immediatePickupPreferred;
    immediatePickupField.classList.toggle('is-unavailable', Boolean(editingOrder));
    editDifference.hidden = !editingOrder;
    if (editingOrder) {
        const difference = total - BigInt(editingOrder.originalTotal);
        editDifference.textContent = difference > 0n ? '추가로 받을 금액: ' + formatWon(difference)
            : difference < 0n ? '돌려줄 금액: ' + formatWon(-difference) : '차액 없음';
        editDifference.classList.toggle('is-refund', difference < 0n);
    }
    shortcut.hidden = cart.size === 0;
    registerPage.classList.toggle('has-cart', cart.size > 0);
    shortcut.querySelector('.cart-shortcut-count').textContent =
        `선택한 메뉴 · ${[...cart.values()].reduce((sum, item) => sum + item.quantity, 0)}개`;
    shortcut.querySelector('.cart-shortcut-preview').textContent =
        sortedItems.map(([, item]) => `${itemLabel(item)} ${item.quantity}개`).join(' · ');
    shortcut.querySelector('.cart-shortcut-total').textContent = formatWon(total);
    document.querySelectorAll('.register-menu-item').forEach(menu => {
        const count = [...cart.values()]
            .filter(item => item.menuId === menu.dataset.menuId)
            .reduce((sum, item) => sum + item.quantity, 0);
        const badge = menu.querySelector('.register-menu-selected-count');
        badge.hidden = count === 0;
        badge.textContent = count;
        menu.classList.toggle('is-in-cart', count > 0);
    });
}

function bindPosMenuItems() {
    document.querySelectorAll('.register-menu-item').forEach(menu => {
        menu.addEventListener('click', () => {
            if (editMode) {
                if (swapMode) chooseSwapItem('menu', menu.dataset.menuId, menu.closest('.pos-menu-card'));
                else showMenuEditor(menu);
                return;
            }
            if (menu.dataset.menuAvailable !== 'true') return;
            const id = menu.dataset.menuId;
            if (!confirmStockShortage(id, cartMenuQuantity(id) + 1)) return;
            const key = JSON.stringify([id, []]);
            const existing = cart.get(key);
            if (existing) {
                if (existing.quantity >= 99) {
                    alert('한 메뉴는 최대 99개까지 담을 수 있습니다.');
                    return;
                }
                existing.quantity++;
            } else cart.set(key, {
                menuId: id,
                name: menu.dataset.menuName,
                price: menu.dataset.menuPrice,
                quantity: 1,
                optionIds: [],
                optionNames: []
            });
            selectedCartKey = key;
            renderCart();
        });
    });
}

bindPosMenuItems();
selectCategory(selectedCategoryId);
applyMenuSearch();
updateOptionPagination();
renderCart();

document.addEventListener('click', event => {
    const action = event.target.closest('.pos-option-add, .pos-option-remove');
    if (!action) return;
    const option = action.closest('.pos-option-tile');
    if (editMode) {
        if (swapMode) chooseSwapItem('option', option.dataset.optionId, option);
        else showOptionEditor(option);
        return;
    }
    const item = cart.get(selectedCartKey);
    if (!item) return;
    const options = [...document.querySelectorAll('.register-shared-options [data-option-id]')];
    if (item.optionIds.some(id => !options.some(entry => entry.dataset.optionId === id))) {
        alert('삭제된 옵션이 포함된 항목은 다시 담아주세요.');
        return;
    }
    const counts = new Map();
    item.optionIds.forEach(id => counts.set(id, (counts.get(id) || 0) + 1));
    const optionId = option.dataset.optionId;
    const delta = action.matches('.pos-option-add') ? 1 : -1;
    if (delta > 0 && ((counts.get(optionId) || 0) >= 10 || item.optionIds.length >= 100)) {
        alert('옵션은 한 종류당 10개, 전체 100개까지 추가할 수 있습니다.');
        return;
    }
    counts.set(optionId, Math.max(0, (counts.get(optionId) || 0) + delta));
    const selected = options.flatMap(entry =>
        Array(counts.get(entry.dataset.optionId) || 0).fill(entry.dataset.optionId));
    const nextKey = JSON.stringify([item.menuId, selected]);
    const existing = cart.get(nextKey);
    if (existing && existing.quantity >= 99) {
        alert('같은 옵션의 메뉴는 최대 99개까지 담을 수 있습니다.');
        return;
    }
    const menu = document.querySelector(`.register-menu-item[data-menu-id="${item.menuId}"]`);
    if (!menu || menu.dataset.menuAvailable !== 'true') {
        alert('판매 중인 메뉴에만 옵션을 추가할 수 있습니다.');
        return;
    }
    const nextPrice = selected.reduce((price, id) => {
        const entry = options.find(value => value.dataset.optionId === id);
        return price + BigInt(entry.dataset.additionalPrice);
    }, BigInt(menu.dataset.menuPrice));
    if (nextPrice > 2147483647n) {
        alert('옵션을 포함한 메뉴 가격이 너무 큽니다.');
        return;
    }
    const split = item.quantity > 1;
    if (split) item.quantity--;
    else cart.delete(selectedCartKey);
    if (existing && existing !== item) existing.quantity++;
    else cart.set(nextKey, {
        ...item,
        lineId: split ? null : item.lineId,
        quantity: 1,
        name: menu.dataset.menuName,
        price: nextPrice.toString(),
        optionIds: selected,
        optionNames: options.filter(entry => counts.get(entry.dataset.optionId))
            .map(entry => entry.dataset.optionName
                + (counts.get(entry.dataset.optionId) > 1
                    ? ` ×${counts.get(entry.dataset.optionId)}` : ''))
    });
    selectedCartKey = nextKey;
    renderCart();
});

function clearInlineEditor() {
    document.querySelectorAll('.is-edit-selected').forEach(element => element.classList.remove('is-edit-selected'));
    inlineMenuForm.hidden = true;
    inlineOptionForm.hidden = true;
    inlinePanel.querySelector('.pos-edit-placeholder').hidden = false;
    inlinePanel.querySelector('.pos-edit-panel-title').textContent = '편집할 상품이나 옵션을 선택하세요';
    inlinePanel.querySelector('.pos-edit-message').hidden = true;
}

function showMenuEditor(menu = null, categoryId = selectedCategoryId) {
    document.querySelectorAll('.is-edit-selected').forEach(element => element.classList.remove('is-edit-selected'));
    (menu?.closest('.pos-menu-card') || document.querySelector(
        `.pos-menu-add[data-category-id="${categoryId}"]`))?.classList.add('is-edit-selected');
    inlinePanel.querySelector('.pos-edit-placeholder').hidden = true;
    inlineOptionForm.hidden = true;
    inlineMenuForm.hidden = false;
    inlineMenuForm.action = menu ? `/menus/${menu.dataset.menuId}` : inlineMenuCreateAction;
    inlineMenuForm.dataset.menuId = menu?.dataset.menuId || '';
    inlineMenuForm.elements.name.value = menu?.dataset.menuName || '';
    inlineMenuForm.elements.price.value = menu?.dataset.menuPrice || '';
    inlineMenuForm.elements.categoryId.value = menu?.dataset.categoryId || categoryId || '';
    inlineMenuForm.querySelector('.pos-inline-save').textContent = menu ? '상품 정보 저장' : '상품 추가';
    const availability = inlineMenuForm.querySelector('.pos-inline-availability');
    availability.hidden = !menu;
    availability.textContent = menu?.dataset.menuAvailable === 'true' ? '품절 처리' : '판매 재개';
    inlinePanel.querySelector('.pos-edit-panel-title').textContent = menu ? '상품 정보 수정' : '새 상품 추가';
    inlinePanel.querySelector('.pos-edit-message').hidden = true;
    if (compactRegister.matches) inlinePanel.scrollIntoView({ behavior: 'smooth', block: 'start' });
    inlineMenuForm.elements.name.focus();
}

function showOptionEditor(option = null) {
    document.querySelectorAll('.is-edit-selected').forEach(element => element.classList.remove('is-edit-selected'));
    (option || document.querySelector('.pos-option-create'))?.classList.add('is-edit-selected');
    inlinePanel.querySelector('.pos-edit-placeholder').hidden = true;
    inlineMenuForm.hidden = true;
    inlineOptionForm.hidden = false;
    inlineOptionForm.action = option ? `/menus/options/${option.dataset.optionId}` : inlineOptionCreateAction;
    inlineOptionForm.dataset.optionId = option?.dataset.optionId || '';
    inlineOptionForm.elements.name.value = option?.dataset.optionName || '';
    inlineOptionForm.elements.additionalPrice.value = option?.dataset.additionalPrice || '';
    inlineOptionForm.querySelector('.pos-inline-save').textContent = option ? '옵션 정보 저장' : '옵션 추가';
    inlinePanel.querySelector('.pos-edit-panel-title').textContent = option ? '옵션 정보 수정' : '새 옵션 추가';
    inlinePanel.querySelector('.pos-edit-message').hidden = true;
    if (compactRegister.matches) inlinePanel.scrollIntoView({ behavior: 'smooth', block: 'start' });
    inlineOptionForm.elements.name.focus();
}

function setEditMode(active) {
    if (!acceptingOrders && !active) return;
    if (!active && swapMode) setSwapMode(false);
    editMode = active;
    registerPage.classList.toggle('is-edit-mode', active);
    editToggle.setAttribute('aria-pressed', String(active));
    editToggle.textContent = active ? '편집 완료' : '편집 모드';
    inlinePanel.hidden = !active;
    if (!active) {
        clearInlineEditor();
        const selected = document.querySelector(`.register-category[data-category-id="${selectedCategoryId}"]`);
        if (selected?.dataset.empty === 'true') {
            selectedCategoryId = document.querySelector('.register-category[data-empty="false"]')?.dataset.categoryId;
            selectCategory(selectedCategoryId);
        }
    }
    applyMenuSearch();
    updateOptionPagination();
    renderCart();
}

editToggle.addEventListener('click', () => setEditMode(!editMode));
if (!acceptingOrders) {
    setEditMode(true);
    editToggle.hidden = true;
}

function menuMutationError(page) {
    const message = page.querySelector('.flash-toast')?.textContent.trim();
    return message?.startsWith('처리하지 못했습니다:') ? message : null;
}

function resetSwapSelection() {
    document.querySelectorAll('.is-swap-first').forEach(element => {
        element.classList.remove('is-swap-first');
        element.querySelector('.register-menu-item, .pos-option-add')?.removeAttribute('aria-pressed');
    });
    swapFirst = null;
}

function setSwapMode(active) {
    swapMode = active;
    registerPage.classList.toggle('is-swap-mode', active);
    swapToggle.setAttribute('aria-pressed', String(active));
    swapToggle.textContent = active ? '변경 취소' : '순서 변경';
    resetSwapSelection();
    clearInlineEditor();
    if (active) {
        inlinePanel.querySelector('.pos-edit-panel-title').textContent = '순서 변경';
        inlinePanel.querySelector('.pos-edit-placeholder').textContent =
            '첫 번째 상품 또는 옵션을 선택하세요. 같은 종류의 두 번째 항목을 누르면 두 위치가 바뀝니다.';
    } else {
        inlinePanel.querySelector('.pos-edit-placeholder').textContent =
            '왼쪽의 상품이나 옵션을 누르면 여기에서 정보를 수정할 수 있습니다. + 칸으로 새 항목을 추가하세요.';
    }
    updateOptionPagination();
}

swapToggle.addEventListener('click', () => setSwapMode(!swapMode));

async function chooseSwapItem(kind, id, element) {
    if (swapPending) return;
    const message = inlinePanel.querySelector('.pos-edit-message');
    message.hidden = true;
    if (!swapFirst) {
        swapFirst = { kind, id };
        element.classList.add('is-swap-first');
        element.querySelector('.register-menu-item, .pos-option-add')?.setAttribute('aria-pressed', 'true');
        inlinePanel.querySelector('.pos-edit-placeholder').textContent =
            `첫 번째 ${kind === 'menu' ? '상품' : '옵션'}을 선택했습니다. 같은 종류의 두 번째 항목을 누르세요.`;
        return;
    }
    if (swapFirst.kind !== kind) {
        message.textContent = '상품과 옵션은 서로 순서를 바꿀 수 없습니다. 같은 종류를 선택해주세요.';
        message.hidden = false;
        return;
    }
    if (swapFirst.id === id) {
        resetSwapSelection();
        inlinePanel.querySelector('.pos-edit-placeholder').textContent = '첫 번째 상품 또는 옵션을 선택하세요.';
        return;
    }
    swapPending = true;
    swapToggle.disabled = true;
    editToggle.disabled = true;
    try {
        const body = new FormData(inlineMenuForm);
        body.append('firstId', swapFirst.id);
        body.append('secondId', id);
        const path = kind === 'menu' ? '/menus/swap' : '/menus/options/swap';
        const response = await fetch(path, {
            method: 'POST', body, credentials: 'same-origin', headers: { Accept: 'text/html' }
        });
        if (new URL(response.url).pathname === '/login') {
            window.top.location.assign('/login');
            return;
        }
        if (!response.ok) throw new Error('순서를 바꾸지 못했습니다.');
        const page = new DOMParser().parseFromString(await response.text(), 'text/html');
        const error = menuMutationError(page);
        if (error) throw new Error(error);
        await refreshOrderMenus(true);
        await reloadAdminPanels();
        resetSwapSelection();
        inlinePanel.querySelector('.pos-edit-placeholder').textContent =
            '순서를 바꿨습니다. 계속하려면 첫 번째 상품 또는 옵션을 선택하세요.';
    } catch (error) {
        message.textContent = error.message || '순서를 바꾸지 못했습니다.';
        message.hidden = false;
        resetSwapSelection();
    } finally {
        swapPending = false;
        swapToggle.disabled = false;
        editToggle.disabled = false;
    }
}

document.addEventListener('click', event => {
    if (!editMode || swapMode) return;
    const menuAdd = event.target.closest('.pos-menu-add');
    if (menuAdd) showMenuEditor(null, menuAdd.dataset.categoryId);
    if (event.target.closest('.pos-option-create')) showOptionEditor();
});

async function reloadAdminPanels() {
    const current = document.querySelector('.pos-admin-panels');
    const response = await fetch(window.location.href, {
        credentials: 'same-origin',
        cache: 'no-store'
    });
    if (!response.ok) throw new Error('편집 목록을 다시 가져오지 못했습니다.');
    const nextPage = new DOMParser().parseFromString(await response.text(), 'text/html');
    const next = nextPage.querySelector('.pos-admin-panels');
    if (!next) throw new Error('편집 목록을 다시 가져오지 못했습니다.');
    current.replaceWith(next);
    const categoryOptions = [...next.querySelectorAll('.pos-product-category-select option')];
    const selected = inlineMenuForm.elements.categoryId.value;
    inlineMenuForm.elements.categoryId.replaceChildren(...categoryOptions.map(option => option.cloneNode(true)));
    if (categoryOptions.some(option => option.value === selected)) inlineMenuForm.elements.categoryId.value = selected;
}

async function submitInlineChange(form) {
    const message = inlinePanel.querySelector('.pos-edit-message');
    message.hidden = true;
    const button = form.querySelector('.pos-inline-save');
    button.disabled = true;
    const menuId = form.dataset.menuId;
    const optionId = form.dataset.optionId;
    const name = form.elements.name.value;
    const categoryId = form.elements.categoryId?.value;
    try {
        const response = await fetch(form.action, {
            method: 'POST', body: new FormData(form), credentials: 'same-origin',
            headers: { Accept: 'text/html' }
        });
        if (new URL(response.url).pathname === '/login') {
            window.top.location.assign('/login');
            return;
        }
        if (!response.ok) throw new Error('변경 사항을 저장하지 못했습니다.');
        const resultPage = new DOMParser().parseFromString(await response.text(), 'text/html');
        const error = menuMutationError(resultPage);
        if (error) throw new Error(error);
        if (categoryId) selectedCategoryId = categoryId;
        await refreshOrderMenus(true);
        await reloadAdminPanels();
        if (form === inlineMenuForm) {
            const menus = [...document.querySelectorAll('.register-menu-item')];
            showMenuEditor(menus.find(menu => menu.dataset.menuId === menuId)
                || menus.find(menu => menu.dataset.menuName === name && menu.dataset.categoryId === categoryId));
        } else {
            const options = [...document.querySelectorAll('.pos-option-tile')];
            showOptionEditor(options.find(option => option.dataset.optionId === optionId)
                || options.find(option => option.dataset.optionName === name));
        }
    } catch (error) {
        message.textContent = error.message || '변경 사항을 저장하지 못했습니다.';
        message.hidden = false;
    } finally {
        button.disabled = false;
    }
}

async function submitDirectDelete(form) {
    const button = form.querySelector('button[type="submit"]');
    button.disabled = true;
    try {
        const response = await fetch(form.action, {
            method: 'POST', body: new FormData(form), credentials: 'same-origin',
            headers: { Accept: 'text/html' }
        });
        if (new URL(response.url).pathname === '/login') {
            window.top.location.assign('/login');
            return;
        }
        if (!response.ok) throw new Error('삭제하지 못했습니다.');
        const resultPage = new DOMParser().parseFromString(await response.text(), 'text/html');
        const error = menuMutationError(resultPage);
        if (error) throw new Error(error);
        await refreshOrderMenus(true);
        await reloadAdminPanels();
        clearInlineEditor();
    } catch (error) {
        alert(error.message || '삭제하지 못했습니다.');
        button.disabled = false;
    }
}

document.addEventListener('submit', event => {
    const form = event.target;
    if (event.defaultPrevented) return;
    if (form.matches('[data-pos-inline-form]')) {
        event.preventDefault();
        submitInlineChange(form);
    } else if (form.matches('[data-pos-direct-form]')) {
        event.preventDefault();
        submitDirectDelete(form);
    }
});

inlineMenuForm.querySelector('.pos-inline-availability').addEventListener('click', async event => {
    const id = inlineMenuForm.dataset.menuId;
    if (!id) return;
    const button = event.currentTarget;
    button.disabled = true;
    try {
        const response = await fetch(`/menus/${id}/toggle`, {
            method: 'POST', body: new FormData(inlineMenuForm), credentials: 'same-origin',
            headers: { Accept: 'text/html' }
        });
        if (!response.ok) throw new Error('판매 상태를 바꾸지 못했습니다.');
        await refreshOrderMenus(true);
        const menu = document.querySelector(`.register-menu-item[data-menu-id="${id}"]`);
        if (menu) showMenuEditor(menu);
    } catch (error) {
        const message = inlinePanel.querySelector('.pos-edit-message');
        message.textContent = error.message || '판매 상태를 바꾸지 못했습니다.';
        message.hidden = false;
    } finally {
        button.disabled = false;
    }
});

function syncProductDialog(dialog, categoryId = selectedCategoryId) {
    const picker = dialog.querySelector('.pos-product-category-select');
    const createCategory = dialog.querySelector('.pos-product-create-category');
    if (!picker || !createCategory || !picker.options.length) return;
    if ([...picker.options].some(option => option.value === categoryId)) picker.value = categoryId;
    const id = picker.value;
    createCategory.value = id;
    dialog.querySelectorAll('.pos-product-group').forEach(group => {
        group.hidden = group.dataset.categoryId !== id;
    });
}

function openAdminDialog(name, categoryId = selectedCategoryId) {
    const dialog = document.querySelector(`.pos-admin-dialog[data-admin-dialog="${name}"]`);
    if (!dialog) return;
    if (name === 'product') syncProductDialog(dialog, categoryId);
    dialog.showModal();
}

async function refreshAdminPanels(dialogName, categoryId) {
    const current = document.querySelector('.pos-admin-panels');
    const response = await fetch(window.location.href, {
        credentials: 'same-origin',
        cache: 'no-store'
    });
    if (!response.ok) throw new Error('관리 목록을 다시 가져오지 못했습니다.');
    const nextPage = new DOMParser().parseFromString(await response.text(), 'text/html');
    const next = nextPage.querySelector('.pos-admin-panels');
    if (!next) throw new Error('관리 목록을 다시 가져오지 못했습니다.');
    current.querySelector('.pos-admin-dialog[open]')?.close();
    current.replaceWith(next);
    const selected = inlineMenuForm.elements.categoryId.value;
    const categories = [...next.querySelectorAll('.pos-product-category-select option')];
    inlineMenuForm.elements.categoryId.replaceChildren(...categories.map(option => option.cloneNode(true)));
    if (categories.some(option => option.value === selected)) inlineMenuForm.elements.categoryId.value = selected;
    openAdminDialog(dialogName, categoryId);
}

async function submitAdminForm(form, body = new FormData(form)) {
    const dialog = form.closest('.pos-admin-dialog');
    const dialogName = dialog.dataset.adminDialog;
    const categoryId = dialog.querySelector('.pos-product-category-select')?.value || selectedCategoryId;
    const message = dialog.querySelector('.pos-admin-message');
    message.hidden = true;
    const buttons = [...form.querySelectorAll('button')];
    buttons.forEach(button => button.disabled = true);
    try {
        const response = await fetch(form.action, {
            method: 'POST',
            body,
            credentials: 'same-origin',
            headers: { Accept: 'text/html' }
        });
        if (new URL(response.url).pathname === '/login') {
            window.top.location.assign('/login');
            return;
        }
        if (!response.ok) throw new Error('변경 사항을 저장하지 못했습니다.');
        const resultPage = new DOMParser().parseFromString(await response.text(), 'text/html');
        const error = menuMutationError(resultPage);
        if (error) throw new Error(error);
        if (form.matches('.pos-product-create')) selectedCategoryId = categoryId;
        await refreshAdminPanels(dialogName, categoryId);
        await refreshOrderMenus(true);
    } catch (error) {
        message.textContent = error.message || '변경 사항을 저장하지 못했습니다.';
        message.hidden = false;
        buttons.forEach(button => button.disabled = false);
    }
}

document.addEventListener('click', event => {
    const opener = event.target.closest('.pos-admin-open');
    if (opener) openAdminDialog(opener.dataset.adminTarget);
    const close = event.target.closest('.pos-admin-close');
    if (close) close.closest('dialog').close();
});

function saveProductOrder(list, original) {
    if ([...list.children].every((row, index) => row === original[index])) return;
    const row = list.firstElementChild;
    const form = row.closest('.pos-product-group').querySelector('.pos-reorder-form');
    const body = new FormData(form);
    [...list.children].forEach(item => body.append('ids', item.dataset.menuId));
    submitAdminForm(form, body).then(() => {
        if (form.isConnected && !form.closest('dialog').querySelector('.pos-admin-message').hidden) {
            list.replaceChildren(...original);
        }
    });
}

let draggingProduct = null;

document.addEventListener('pointerdown', event => {
    const grip = event.target.closest('.pos-product-grip');
    if (!grip || (event.pointerType === 'mouse' && event.button !== 0)) return;
    const row = grip.closest('.pos-product-row');
    draggingProduct = {
        pointerId: event.pointerId,
        row,
        list: row.parentElement,
        original: [...row.parentElement.children]
    };
    row.classList.add('is-dragging');
    grip.setPointerCapture(event.pointerId);
});

document.addEventListener('pointermove', event => {
    if (!draggingProduct || event.pointerId !== draggingProduct.pointerId) return;
    const { row, list } = draggingProduct;
    const target = [...list.children].find(item =>
        item !== row && event.clientY < item.getBoundingClientRect().top + item.offsetHeight / 2);
    if (target) list.insertBefore(row, target);
    else list.append(row);
});

document.addEventListener('pointerup', event => {
    if (!draggingProduct || event.pointerId !== draggingProduct.pointerId) return;
    const { row, list, original } = draggingProduct;
    row.classList.remove('is-dragging');
    draggingProduct = null;
    saveProductOrder(list, original);
});

document.addEventListener('pointercancel', event => {
    if (!draggingProduct || event.pointerId !== draggingProduct.pointerId) return;
    const { row, list, original } = draggingProduct;
    row.classList.remove('is-dragging');
    list.replaceChildren(...original);
    draggingProduct = null;
});

document.addEventListener('keydown', event => {
    if (!event.target.matches('.pos-product-grip')) return;
    if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') return;
    event.preventDefault();
    const row = event.target.closest('.pos-product-row');
    const list = row.parentElement;
    const sibling = event.key === 'ArrowUp' ? row.previousElementSibling : row.nextElementSibling;
    if (!sibling) return;
    const original = [...list.children];
    if (event.key === 'ArrowUp') list.insertBefore(row, sibling);
    else list.insertBefore(sibling, row);
    event.target.focus();
    saveProductOrder(list, original);
});

document.addEventListener('change', event => {
    if (event.target.matches('.pos-product-category-select')) {
        syncProductDialog(event.target.closest('dialog'), event.target.value);
    }
});

document.addEventListener('submit', event => {
    const form = event.target;
    if (!form.matches('[data-pos-admin-form]') || event.defaultPrevented) return;
    event.preventDefault();
    submitAdminForm(form);
});

document.addEventListener('close', event => {
    if (event.target.matches?.('.pos-admin-dialog')) refreshOrderMenus(true);
}, true);

let refreshingMenus = false;
let lastMenuRefresh = Date.now();
async function refreshOrderMenus(force = false) {
    if (refreshingMenus || (!force && Date.now() - lastMenuRefresh < 1500)) return;
    refreshingMenus = true;
    const current = document.querySelector('.register-menu-panel');
    try {
        const response = await fetch(window.location.href, {
            credentials: 'same-origin',
            cache: 'no-store',
            headers: { Accept: 'text/html' }
        });
        if (!response.ok) throw new Error('메뉴 목록을 가져오지 못했습니다.');
        const nextPage = new DOMParser().parseFromString(await response.text(), 'text/html');
        const next = nextPage.querySelector('.register-menu-panel');
        if (!next) throw new Error('메뉴 목록을 가져오지 못했습니다.');
        current.replaceWith(next);
        selectCategory(selectedCategoryId, next);
        bindPosMenuItems();
        applyMenuSearch(next);
        updateOptionPagination(next);
        const options = new Map([...next.querySelectorAll('.register-shared-options [data-option-id]')]
            .map(option => [option.dataset.optionId, option]));
        for (const item of cart.values()) {
            if (item.lineId || item.optionIds.some(id => !options.has(id))) continue;
            const menu = next.querySelector(`.register-menu-item[data-menu-id="${item.menuId}"]`);
            if (!menu) continue;
            item.name = menu.dataset.menuName;
            item.price = item.optionIds.reduce((price, id) =>
                price + BigInt(options.get(id).dataset.additionalPrice),
            BigInt(menu.dataset.menuPrice)).toString();
            const quantities = new Map();
            item.optionIds.forEach(id => quantities.set(id, (quantities.get(id) || 0) + 1));
            item.optionNames = [...quantities].map(([id, count]) =>
                options.get(id).dataset.optionName + (count > 1 ? ` ×${count}` : ''));
        }
        renderCart();
        if (editMode && !inlineMenuForm.hidden && inlineMenuForm.dataset.menuId) {
            next.querySelector(`.register-menu-item[data-menu-id="${inlineMenuForm.dataset.menuId}"]`)
                ?.closest('.pos-menu-card').classList.add('is-edit-selected');
        }
        if (editMode && !inlineOptionForm.hidden && inlineOptionForm.dataset.optionId) {
            next.querySelector(`.pos-option-tile[data-option-id="${inlineOptionForm.dataset.optionId}"]`)
                ?.classList.add('is-edit-selected');
        }
        lastMenuRefresh = Date.now();
    } catch (error) {
        console.warn(error.message);
    } finally {
        refreshingMenus = false;
    }
}

window.addEventListener('focus', () => refreshOrderMenus());
window.addEventListener('pageshow', event => {
    if (event.persisted) refreshOrderMenus(true);
});
document.addEventListener('visibilitychange', () => {
    if (!document.hidden) refreshOrderMenus();
});

shortcut.querySelector('.cart-shortcut-open').addEventListener('click', () => {
    document.querySelector('.register-cart-panel').scrollIntoView({ behavior: 'smooth', block: 'start' });
});

document.querySelector('.cart-clear').addEventListener('click', () => {
    cart.clear();
    memoInput.value = '';
    memoToggle.classList.remove('has-memo');
    renderCart();
});

document.querySelectorAll('.register-edit-order').forEach(button => {
    button.addEventListener('click', () => {
        if ((editingOrder || cart.size > 0)
                && !confirm('현재 장바구니 내용을 선택한 주문으로 바꿀까요?')) return;
        if (!editingOrder) {
            savedCart = new Map(cart);
            savedMemo = memoInput.value;
        }
        editingOrder = {
            originalTotal: button.dataset.originalTotal
        };
        confirmedShortages.clear();
        cart.clear();
        const order = button.closest('.register-order');
        memoInput.value = order.dataset.memo || '';
        memoToggle.classList.toggle('has-memo', Boolean(memoInput.value.trim()));
        memoPanel.hidden = !memoInput.value;
        memoToggle.setAttribute('aria-expanded', String(!memoPanel.hidden));
        order.querySelectorAll('.register-order-item').forEach(line => {
            const optionIds = line.dataset.optionIds
                ? line.dataset.optionIds.split(',') : [];
            const menu = document.querySelector(`.register-menu-item[data-menu-id="${line.dataset.menuId}"]`);
            const legacyOption = optionIds.length === 0
                && (!menu || line.dataset.name !== menu.dataset.menuName);
            const key = legacyOption
                ? JSON.stringify([line.dataset.menuId, optionIds, line.dataset.lineId])
                : JSON.stringify([line.dataset.menuId, optionIds]);
            cart.set(key, {
                lineId: line.dataset.lineId,
                menuId: line.dataset.menuId,
                name: line.dataset.name,
                price: line.dataset.price,
                quantity: Number(line.dataset.quantity),
                optionIds,
                optionNames: optionIds.map(id =>
                    document.querySelector(`.register-shared-options [data-option-id="${id}"]`)
                        ?.dataset.optionName || '이전 옵션')
            });
        });
        orderForm.action = button.dataset.reviseUrl;
        orderButton.textContent = '주문 수정';
        paymentField.hidden = true;
        paymentField.disabled = true;
        editBanner.querySelector('.cart-edit-title').textContent =
            `${button.dataset.orderNumber}번 주문 수정 중`;
        editBanner.hidden = false;
        cartHelp.textContent = '항목을 탭한 뒤 왼쪽 하단에서 옵션을 추가하세요. 확인 후 주문 수정을 눌러 저장해주세요.';
        renderCart();
        setHistoryDrawer(false, false);
        document.querySelector('.register-cart-panel').scrollIntoView({ behavior: 'smooth', block: 'start' });
    });
});

document.querySelectorAll('.register-close-order').forEach(button => {
    button.addEventListener('click', () => {
        button.closest('.register-order').open = false;
    });
});

editBanner.querySelector('.cart-edit-cancel').addEventListener('click', () => {
    cart.clear();
    for (const [key, item] of savedCart || []) cart.set(key, item);
    savedCart = null;
    memoInput.value = savedMemo || '';
    savedMemo = null;
    memoToggle.classList.toggle('has-memo', Boolean(memoInput.value.trim()));
    memoPanel.hidden = !memoInput.value;
    memoToggle.setAttribute('aria-expanded', String(!memoPanel.hidden));
    editingOrder = null;
    confirmedShortages.clear();
    orderForm.action = placeAction;
    orderButton.textContent = '주문하기';
    paymentField.hidden = false;
    paymentField.disabled = false;
    editBanner.hidden = true;
    cartHelp.textContent = placeHelp;
    renderCart();
});

orderForm.addEventListener('submit', event => {
    if (!acceptingOrders || orderButton.disabled || cart.size === 0) {
        event.preventDefault();
        return;
    }
    const shortages = shortageMenuIds();
    for (const menuId of shortages) {
        if (!confirmStockShortage(menuId, cartMenuQuantity(menuId))) {
            event.preventDefault();
            return;
        }
    }
    orderForm.elements.allowInsufficientStock.value = String(shortages.length > 0);
    sortedCartEntries().map(([, item]) => item).forEach((item, index) => {
        function appendItemField(name, value) {
            const input = document.createElement('input');
            input.type = 'hidden';
            input.name = `item_${index}_${name}`;
            input.value = value;
            orderForm.append(input);
        }
        appendItemField('menu', item.menuId);
        appendItemField('quantity', item.quantity);
        if (item.lineId) appendItemField('lineId', item.lineId);
        item.optionIds.forEach(optionId => {
            appendItemField('option', optionId);
        });
    });
    orderButton.disabled = true;
});

document.querySelectorAll('.register-order').forEach(order => {
    order.addEventListener('toggle', () => {
        if (!order.open) return;
        document.querySelectorAll('.register-order').forEach(other => {
            if (other !== order) other.open = false;
        });
    });
});

function printReceiptInPos(receiptUrl, copies) {
    document.querySelector('.receipt-print-frame')?.remove();
    const url = new URL(receiptUrl, window.location.href);
    url.searchParams.set('copies', copies);
    url.searchParams.set('autoPrint', 'true');
    const printFrame = document.createElement('iframe');
    printFrame.className = 'receipt-print-frame';
    printFrame.title = '주문 영수증 인쇄';
    printFrame.src = url.toString();
    document.body.append(printFrame);
}

document.querySelectorAll('.register-order-reprint').forEach(button => {
    button.addEventListener('click', () => {
        const savedCopies = localStorage.getItem('receiptCopies');
        printReceiptInPos(button.dataset.receiptUrl,
            /^[1-5]$/.test(savedCopies || '') ? savedCopies : '1');
    });
});

const selectedOrder = document.querySelector('.register-history').dataset.selectedOrder;
if (selectedOrder) document.querySelectorAll('.register-order').forEach(order => {
    if (order.dataset.orderId === selectedOrder) order.open = true;
});
if (selectedOrder) setHistoryDrawer(true);

const orderCompleteDialog = document.querySelector('.order-complete-dialog');
if (orderCompleteDialog) {
    const printChoices = [...orderCompleteDialog.querySelectorAll('input[name="printReceipt"]')];
    const copies = orderCompleteDialog.querySelector('.order-complete-copies select');
    const confirm = orderCompleteDialog.querySelector('.order-complete-confirm');
    const savedCopies = localStorage.getItem('receiptCopies');
    if (savedCopies === '0') printChoices.find(choice => choice.value === 'false').checked = true;
    else if (/^[1-5]$/.test(savedCopies || '')) copies.value = savedCopies;

    const updatePrintChoice = () => {
        const willPrint = printChoices.find(choice => choice.checked).value === 'true';
        copies.disabled = !willPrint;
        confirm.textContent = willPrint ? '영수증 출력' : '완료';
    };
    printChoices.forEach(choice => choice.addEventListener('change', updatePrintChoice));
    updatePrintChoice();
    confirm.addEventListener('click', () => {
        const willPrint = printChoices.find(choice => choice.checked).value === 'true';
        localStorage.setItem('receiptCopies', willPrint ? copies.value : '0');
        orderCompleteDialog.close();
        if (willPrint) printReceiptInPos(orderCompleteDialog.dataset.receiptUrl, copies.value);
    });
    orderCompleteDialog.showModal();
}
