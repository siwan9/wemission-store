const kitchenOrders = document.querySelector('#kitchen-orders');
const kitchenSession = document.querySelector('#kitchen-session');
const kitchenRefreshStatus = document.querySelector('#kitchen-refresh-status');
let kitchenRefreshing = false;

function updateKitchenOrders(next) {
    const grid = kitchenOrders.querySelector('.kitchen-grid');
    const currentCards = new Map([...grid.children].map(card => [card.dataset.orderId, card]));
    const desiredCards = [...next.querySelectorAll('.kitchen-order-card')].map(incoming => {
        const current = currentCards.get(incoming.dataset.orderId);
        if (!current) return incoming;

        const currentHistory = current.querySelector('.kitchen-order-revisions');
        const incomingHistory = incoming.querySelector('.kitchen-order-revisions');
        if (currentHistory?.open && incomingHistory) incomingHistory.open = true;
        if (current.outerHTML === incoming.outerHTML) return current;

        const focusedSummary = currentHistory?.contains(document.activeElement)
            && document.activeElement.tagName === 'SUMMARY';
        current.replaceWith(incoming);
        if (focusedSummary) incomingHistory?.querySelector('summary')?.focus({ preventScroll: true });
        return incoming;
    });

    const desiredSet = new Set(desiredCards);
    [...grid.children].forEach(card => {
        if (!desiredSet.has(card)) card.remove();
    });
    desiredCards.forEach((card, index) => {
        if (grid.children[index] !== card) grid.insertBefore(card, grid.children[index] || null);
    });

    kitchenOrders.querySelector('.kitchen-empty').classList.toggle('is-hidden', desiredCards.length > 0);
    kitchenOrders.dataset.sessionId = next.dataset.sessionId;
    kitchenSession.textContent = next.dataset.sessionLabel;
}

async function refreshKitchen() {
    if (kitchenRefreshing || document.hidden) return;
    kitchenRefreshing = true;
    try {
        const status = encodeURIComponent(kitchenOrders.dataset.status);
        const response = await fetch(`/kitchen/orders/fragment?status=${status}`, { cache: 'no-store' });
        if (!response.ok || !response.headers.get('content-type')?.includes('text/html'))
            throw new Error('주문 목록을 가져오지 못했습니다.');
        const html = new DOMParser().parseFromString(await response.text(), 'text/html');
        const next = html.querySelector('#kitchen-orders');
        if (!next || next.dataset.status !== kitchenOrders.dataset.status)
            throw new Error('주문 목록 형식이 올바르지 않습니다.');
        updateKitchenOrders(next);
        if (kitchenRefreshStatus.textContent !== '주문을 3초마다 자동 갱신합니다.')
            kitchenRefreshStatus.textContent = '주문을 3초마다 자동 갱신합니다.';
        kitchenRefreshStatus.classList.remove('is-error');
    } catch (error) {
        if (kitchenRefreshStatus.textContent !== '연결을 확인 중입니다. 마지막 주문 목록을 표시합니다.')
            kitchenRefreshStatus.textContent = '연결을 확인 중입니다. 마지막 주문 목록을 표시합니다.';
        kitchenRefreshStatus.classList.add('is-error');
    } finally {
        kitchenRefreshing = false;
    }
}

window.setInterval(refreshKitchen, 3000);
document.addEventListener('visibilitychange', () => {
    if (!document.hidden) refreshKitchen();
});
