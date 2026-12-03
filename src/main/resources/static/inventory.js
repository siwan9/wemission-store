const inventoryTabs = [...document.querySelectorAll('[data-inventory-category]')];
const inventoryRows = [...document.querySelectorAll('.inventory-item[data-category-id]')];
const filterEmpty = document.querySelector('.inventory-filter-empty');

function selectInventoryCategory(id) {
    if (!inventoryTabs.some(tab => tab.dataset.inventoryCategory === id)) id = 'all';
    inventoryTabs.forEach(tab => {
        const selected = tab.dataset.inventoryCategory === id;
        tab.classList.toggle('is-selected', selected);
        tab.setAttribute('aria-pressed', String(selected));
    });
    let visible = 0;
    inventoryRows.forEach(row => {
        row.hidden = id !== 'all' && row.dataset.categoryId !== id;
        if (!row.hidden) visible++;
    });
    filterEmpty.hidden = visible > 0 || inventoryRows.length === 0;
    try {
        sessionStorage.setItem('inventoryCategory', id);
    } catch (error) {
        // Category filtering still works when browser storage is unavailable.
    }
}

inventoryTabs.forEach(tab => tab.addEventListener('click', () =>
    selectInventoryCategory(tab.dataset.inventoryCategory)));
let initialCategory = 'all';
try {
    initialCategory = sessionStorage.getItem('inventoryCategory') || 'all';
} catch (error) {
    // Use the all-products view when browser storage is unavailable.
}
selectInventoryCategory(initialCategory);

function showInventoryStatus(row, message, error = false) {
    const status = row.querySelector('.inventory-row-status');
    clearTimeout(row.statusTimer);
    status.textContent = message;
    status.classList.toggle('is-error', error);
    status.hidden = false;
    if (!error) row.statusTimer = setTimeout(() => status.hidden = true, 2200);
}

function clearInventoryStatus(row) {
    const status = row.querySelector('.inventory-row-status');
    clearTimeout(row.statusTimer);
    status.textContent = '';
    status.hidden = true;
}

async function postInventoryForm(form) {
    const response = await fetch(form.action, {
        method: 'POST',
        body: new FormData(form),
        credentials: 'same-origin',
        headers: { Accept: 'text/html' }
    });
    if (new URL(response.url).pathname === '/login') {
        window.top.location.assign('/login');
        throw new Error('로그인이 필요합니다.');
    }
    if (!response.ok) throw new Error('저장하지 못했습니다. 다시 시도해주세요.');
    const page = new DOMParser().parseFromString(await response.text(), 'text/html');
    const alert = page.querySelector('.selection-alert');
    if (alert) {
        const error = new Error(alert.textContent.trim());
        error.page = page;
        throw error;
    }
}

document.querySelectorAll('.inventory-managed-form, .inventory-sold-out-form').forEach(form => {
    const row = form.closest('.inventory-item');
    const checkbox = form.querySelector('input[type="checkbox"]');
    let confirmed = checkbox.checked;
    let saving = false;
    form.addEventListener('submit', event => event.preventDefault());
    checkbox.addEventListener('change', async () => {
        if (saving) {
            checkbox.checked = confirmed;
            return;
        }
        const submitted = checkbox.checked;
        saving = true;
        clearInventoryStatus(row);
        try {
            await postInventoryForm(form);
            confirmed = submitted;
            checkbox.checked = submitted;
        } catch (error) {
            checkbox.checked = confirmed;
            showInventoryStatus(row, error.message, true);
        } finally {
            saving = false;
        }
    });
});

document.querySelectorAll('.inventory-quantity-form').forEach(form => {
    const row = form.closest('.inventory-item');
    const input = form.querySelector('input[name="quantity"]');
    const expected = form.querySelector('input[name="expectedQuantity"]');
    let timer;
    let saving = false;

    async function saveQuantity() {
        clearTimeout(timer);
        if (saving || input.value === expected.value) return;
        if (!input.checkValidity()) {
            if (document.activeElement !== input)
                showInventoryStatus(row, '0~1,000,000개로 입력해주세요.', true);
            return;
        }
        const submitted = input.value;
        saving = true;
        let completed = false;
        clearInventoryStatus(row);
        try {
            await postInventoryForm(form);
            expected.value = submitted;
            completed = true;
        } catch (error) {
            const updated = error.page?.querySelector(
                `.inventory-item[data-menu-id="${row.dataset.menuId}"] input[name="quantity"]`);
            if (updated) {
                expected.value = updated.value;
                input.value = updated.value;
            }
            showInventoryStatus(row, error.message, true);
        } finally {
            saving = false;
            if (completed && input.value !== expected.value)
                timer = setTimeout(saveQuantity, 650);
        }
    }

    input.addEventListener('input', () => {
        clearTimeout(timer);
        timer = setTimeout(saveQuantity, 650);
    });
    input.addEventListener('change', saveQuantity);
    form.addEventListener('submit', event => {
        event.preventDefault();
        saveQuantity();
    });
});
