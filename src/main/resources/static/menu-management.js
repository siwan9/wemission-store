document.addEventListener('toggle', event => {
    const editor = event.target;
    if (!(editor instanceof HTMLDetailsElement) || !editor.matches('.menu-category-chip') || !editor.open) return;

    document.querySelectorAll('.menu-category-chip').forEach(other => {
        if (other !== editor) other.open = false;
    });
}, true);

document.addEventListener('click', event => {
    const close = event.target.closest('.menu-editor-sheet-close');
    if (close) close.closest('details').open = false;
});

function syncMenuEditorModal() {
    document.body.classList.toggle('menu-editor-open', Boolean(document.querySelector('.menu-card-editor[open]')));
}

document.addEventListener('toggle', event => {
    if (event.target.matches?.('.menu-card-editor')) syncMenuEditorModal();
}, true);

document.addEventListener('keydown', event => {
    if (event.key === 'Escape') document.querySelector('.menu-card-editor[open]')?.removeAttribute('open');
});

document.addEventListener('click', event => {
    if (event.target.matches?.('.menu-card-editor[open]')) event.target.open = false;
});

let catalogSearchQuery = '';
const normalizeCatalogSearch = value => value.normalize('NFKC').replace(/\s+/g, '').toLocaleLowerCase('ko-KR');

function applyCatalogSearch() {
    const catalog = document.querySelector('.menu-catalog');
    if (!catalog) return;
    const input = catalog.querySelector('#catalog-menu-search');
    if (input.value !== catalogSearchQuery) input.value = catalogSearchQuery;
    const query = normalizeCatalogSearch(catalogSearchQuery);
    let matchCount = 0;

    catalog.querySelectorAll('.menu-category-section').forEach(section => {
        let categoryMatches = 0;
        section.querySelectorAll('.menu-card').forEach(card => {
            const name = normalizeCatalogSearch(card.querySelector('.menu-card-main h4').textContent);
            const matches = !query || name.includes(query);
            card.hidden = !matches;
            if (matches) categoryMatches++;
        });
        section.hidden = Boolean(query) && categoryMatches === 0;
        const count = section.querySelector('header span[data-total-count]');
        count.textContent = `${query ? categoryMatches : count.dataset.totalCount}개 메뉴`;
        matchCount += categoryMatches;
    });

    const result = catalog.querySelector('.menu-catalog-search-result');
    result.hidden = !query;
    result.textContent = matchCount === 0 ? '검색 결과가 없습니다.' : `${matchCount}개 메뉴를 찾았습니다.`;
    catalog.querySelector('.menu-catalog-search-clear').hidden = !query;
}

document.addEventListener('input', event => {
    if (!event.target.matches('#catalog-menu-search')) return;
    catalogSearchQuery = event.target.value;
    applyCatalogSearch();
});

document.addEventListener('click', event => {
    if (!event.target.closest('.menu-catalog-search-clear')) return;
    catalogSearchQuery = '';
    applyCatalogSearch();
    document.querySelector('#catalog-menu-search').focus();
});

applyCatalogSearch();

const pendingReorders = new WeakMap();
const suppressedCategoryClicks = new WeakSet();

document.addEventListener('click', event => {
    const summary = event.target.closest('.menu-category-chip summary');
    if (!summary || !suppressedCategoryClicks.has(summary)) return;
    event.preventDefault();
    event.stopImmediatePropagation();
    suppressedCategoryClicks.delete(summary);
}, true);

document.addEventListener('contextmenu', event => {
    if (event.target.closest('.menu-category-chip summary')) event.preventDefault();
});

function restoreReorder(form) {
    const pending = pendingReorders.get(form);
    if (!pending) return;
    pending.list.replaceChildren(...pending.original);
    pendingReorders.delete(form);
    delete pending.list.dataset.saving;
}

function updateMenuNumbers(list) {
    [...list.children].forEach((card, index) => {
        const number = card.querySelector('.menu-card-number');
        if (!number) return;
        number.textContent = String(index + 1).padStart(2, '0');
        number.setAttribute('aria-label', `순서 ${index + 1}`);
    });
}

function menuDragSurface(target) {
    const body = target.closest('.menu-card-body');
    if (!body || target.closest('.menu-card-actions, button, input, select, textarea, a, label, form, details'))
        return null;
    return body;
}

function reorderAt(item, list, x, y) {
    item.style.pointerEvents = 'none';
    const target = document.elementFromPoint(x, y)?.closest('.menu-category-item, .menu-card');
    item.style.pointerEvents = '';
    if (!target || target === item || target.parentElement !== list) return;

    const bounds = target.getBoundingClientRect();
    const sameRow = Math.abs(item.getBoundingClientRect().top - bounds.top) < 8;
    const before = list.dataset.reorderList === 'categories' || sameRow
        ? x < bounds.left + bounds.width / 2
        : y < bounds.top + bounds.height / 2;
    list.insertBefore(item, before ? target : target.nextSibling);
    if (list.dataset.reorderList === 'menus') updateMenuNumbers(list);
}

function saveReorder(list, original) {
    if (original.every((node, index) => list.children[index] === node)) return;
    const form = list.previousElementSibling;
    form.querySelectorAll('input[name="ids"]').forEach(input => input.remove());
    [...list.children].forEach(node => {
        const input = document.createElement('input');
        input.type = 'hidden';
        input.name = 'ids';
        input.value = node.dataset.categoryId || node.dataset.menuId;
        form.append(input);
    });
    pendingReorders.set(form, { list, original });
    list.dataset.saving = 'true';
    form.requestSubmit();
}

function endReorder(item, list) {
    item.classList.remove('menu-dragging', 'menu-drag-ready');
    if (list.dataset.reorderList === 'menus') updateMenuNumbers(list);
}

document.addEventListener('pointerdown', event => {
    const summary = event.target.closest('.menu-category-chip summary');
    const surface = menuDragSurface(event.target);
    if ((!summary && !surface) || event.button !== 0 || (surface && event.pointerType === 'touch')) return;

    const item = summary ? summary.closest('.menu-category-item') : surface.closest('.menu-card');
    const list = item?.parentElement;
    if (!list?.matches('[data-reorder-list]') || list.children.length < 2 || list.dataset.saving) return;

    (summary || surface).setPointerCapture(event.pointerId);
    const original = [...list.children];
    const startX = event.clientX;
    const startY = event.clientY;
    let dragging = false;
    let armed = false;
    let cancelled = false;
    const holdTimer = setTimeout(() => {
        armed = true;
        item.classList.add('menu-drag-ready');
    }, 350);

    function onMove(moveEvent) {
        if (moveEvent.pointerId !== event.pointerId) return;
        const distance = Math.hypot(moveEvent.clientX - startX, moveEvent.clientY - startY);
        if (!armed) {
            if (distance >= 8) {
                clearTimeout(holdTimer);
                cancelled = true;
            }
            return;
        }
        if (cancelled || (!dragging && distance < 6)) return;
        if (!dragging) {
            dragging = true;
            item.classList.add('menu-dragging');
        }
        reorderAt(item, list, moveEvent.clientX, moveEvent.clientY);
    }

    function cleanup() {
        clearTimeout(holdTimer);
        document.removeEventListener('pointermove', onMove);
        document.removeEventListener('pointerup', finish);
        document.removeEventListener('pointercancel', cancel);
        endReorder(item, list);
        if (summary && (armed || cancelled)) {
            suppressedCategoryClicks.add(summary);
            setTimeout(() => suppressedCategoryClicks.delete(summary), 0);
        }
    }

    function finish(endEvent) {
        if (endEvent.pointerId !== event.pointerId) return;
        cleanup();
        if (dragging) saveReorder(list, original);
    }

    function cancel(cancelEvent) {
        if (cancelEvent.pointerId !== event.pointerId) return;
        cleanup();
        list.replaceChildren(...original);
        if (list.dataset.reorderList === 'menus') updateMenuNumbers(list);
    }

    document.addEventListener('pointermove', onMove);
    document.addEventListener('pointerup', finish);
    document.addEventListener('pointercancel', cancel);
});

document.addEventListener('touchstart', event => {
    if (event.touches.length !== 1) return;
    const surface = menuDragSurface(event.target);
    const item = surface?.closest('.menu-card');
    const list = item?.parentElement;
    if (!list?.matches('[data-reorder-list="menus"]') || list.children.length < 2 || list.dataset.saving)
        return;

    const touchId = event.changedTouches[0].identifier;
    const startX = event.changedTouches[0].clientX;
    const startY = event.changedTouches[0].clientY;
    const original = [...list.children];
    let armed = false;
    let dragging = false;
    let cancelled = false;
    const holdTimer = setTimeout(() => {
        if (cancelled) return;
        armed = true;
        item.classList.add('menu-drag-ready');
    }, 350);

    function matchingTouch(touchEvent) {
        return [...touchEvent.changedTouches].find(touch => touch.identifier === touchId);
    }

    function onMove(moveEvent) {
        const touch = matchingTouch(moveEvent);
        if (!touch) return;
        const distance = Math.hypot(touch.clientX - startX, touch.clientY - startY);
        if (!armed) {
            if (distance >= 8) {
                cancelled = true;
                clearTimeout(holdTimer);
            }
            return;
        }
        moveEvent.preventDefault();
        if (!dragging && distance < 6) return;
        if (!dragging) {
            dragging = true;
            item.classList.add('menu-dragging');
        }
        reorderAt(item, list, touch.clientX, touch.clientY);
    }

    function cleanup() {
        clearTimeout(holdTimer);
        document.removeEventListener('touchmove', onMove);
        document.removeEventListener('touchend', finish);
        document.removeEventListener('touchcancel', cancel);
        endReorder(item, list);
    }

    function finish(endEvent) {
        if (!matchingTouch(endEvent)) return;
        cleanup();
        if (dragging) saveReorder(list, original);
    }

    function cancel(cancelEvent) {
        if (!matchingTouch(cancelEvent)) return;
        cleanup();
        list.replaceChildren(...original);
        updateMenuNumbers(list);
    }

    document.addEventListener('touchmove', onMove, { passive: false });
    document.addEventListener('touchend', finish);
    document.addEventListener('touchcancel', cancel);
}, { passive: true });

function showMenuMessage(message) {
    document.querySelector('.menu-management > .selection-alert')?.remove();
    if (!message) return;

    const alert = document.createElement('p');
    alert.className = 'selection-alert';
    alert.setAttribute('role', 'alert');
    alert.textContent = message;
    document.querySelector('.menu-page-heading').after(alert);
}

function replaceMenuRegion(currentPage, updatedPage, selector) {
    const current = currentPage.querySelector(selector);
    const updated = updatedPage.querySelector(selector);
    if (!current || !updated) throw new Error('변경된 화면을 불러오지 못했습니다.');
    current.replaceWith(updated);
}

document.addEventListener('submit', async event => {
    const form = event.target;
    if (!(form instanceof HTMLFormElement) || !form.matches('[data-menu-refresh]') || event.defaultPrevented) return;

    event.preventDefault();
    const submitter = event.submitter;
    const refresh = form.dataset.menuRefresh;
    const menuId = form.closest('.menu-card')?.dataset.menuId;
    if (submitter) submitter.disabled = true;

    try {
        const body = new FormData(form);
        if (submitter?.name) body.append(submitter.name, submitter.value);
        const response = await fetch(form.action, {
            method: 'POST',
            body,
            headers: { Accept: 'text/html' },
            credentials: 'same-origin'
        });
        if (new URL(response.url).pathname === '/login') {
            window.location.assign(response.url);
            return;
        }
        if (!response.ok) throw new Error('요청을 처리하지 못했습니다.');

        const updatedPage = new DOMParser().parseFromString(await response.text(), 'text/html');
        if (!updatedPage.querySelector('.menu-management')) throw new Error('변경된 화면을 불러오지 못했습니다.');

        const message = updatedPage.querySelector('.menu-management > .selection-alert');
        if (message) {
            restoreReorder(form);
            showMenuMessage(message.textContent);
            return;
        }

        if (refresh === 'categories') {
            replaceMenuRegion(document, updatedPage, '.menu-category-list');
            replaceMenuRegion(document, updatedPage, '.menu-catalog');

            const currentMenuForm = document.querySelector('.menu-create-form');
            const updatedMenuForm = updatedPage.querySelector('.menu-create-form');
            if (currentMenuForm && updatedMenuForm) {
                replaceMenuRegion(currentMenuForm, updatedMenuForm, 'select[name="categoryId"]');
            } else {
                replaceMenuRegion(document, updatedPage, '.menu-new-card');
            }
            if (form.matches('.menu-category-create')) form.reset();
        } else if (refresh === 'catalog') {
            replaceMenuRegion(document, updatedPage, '.menu-catalog');
            if (form.matches('.menu-create-form')) {
                form.reset();
            }
        } else if (refresh === 'options') {
            replaceMenuRegion(document, updatedPage, '.menu-shared-options');
        } else if (refresh === 'card' && menuId) {
            replaceMenuRegion(document, updatedPage, `.menu-card[data-menu-id="${menuId}"]`);
        } else {
            throw new Error('변경된 화면을 불러오지 못했습니다.');
        }
        applyCatalogSearch();
        syncMenuEditorModal();
        showMenuMessage('');
    } catch (error) {
        restoreReorder(form);
        showMenuMessage(error.message || '요청을 처리하지 못했습니다.');
    } finally {
        const pending = pendingReorders.get(form);
        if (pending) {
            delete pending.list.dataset.saving;
            pendingReorders.delete(form);
        }
        if (submitter) submitter.disabled = false;
    }
});

document.addEventListener('submit', async event => {
    const form = event.target;
    if (!(form instanceof HTMLFormElement) || !form.matches('.menu-status-form')) return;

    event.preventDefault();
    const button = form.querySelector('.menu-status-button');
    button.disabled = true;

    try {
        const response = await fetch(`${form.action}/status`, {
            method: 'POST',
            body: new FormData(form),
            headers: { Accept: 'application/json' },
            credentials: 'same-origin'
        });
        if (!response.ok || !response.headers.get('content-type')?.includes('application/json')) {
            throw new Error('상태 변경 요청에 실패했습니다.');
        }

        const { active } = await response.json();
        if (typeof active !== 'boolean') throw new Error('응답 형식을 확인할 수 없습니다.');

        button.classList.toggle('is-on', active);
        button.classList.toggle('is-off', !active);
        button.textContent = active ? '판매 가능' : '품절';
        button.setAttribute('aria-pressed', String(active));
        button.setAttribute('aria-label', `${button.dataset.menuName} ${active ? '품절 처리' : '판매 재개'}`);
        button.title = `모든 캠프에서 ${active ? '품절 처리' : '판매 재개'}`;
    } catch (error) {
        showMenuMessage('판매 상태를 바꾸지 못했습니다. 다시 시도해주세요.');
    } finally {
        button.disabled = false;
    }
});
