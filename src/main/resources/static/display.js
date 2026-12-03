const displaySession = document.querySelector('#display-session');
const displaySync = document.querySelector('#display-sync');
let displayRefreshing = false;
let displayManualRefresh = false;

function updateDisplayNumbers(id, numbers) {
    const list = document.querySelector(`#display-${id}`);
    const empty = document.querySelector(`#display-${id}-empty`);
    const current = [...list.children].map(element => Number(element.dataset.number));
    if (current.length !== numbers.length || current.some((number, index) => number !== numbers[index])) {
        list.replaceChildren(...numbers.map(number => {
            const item = document.createElement('div');
            const value = document.createElement('span');
            const suffix = document.createElement('small');
            item.className = 'display-number';
            item.dataset.number = String(number);
            value.textContent = String(number);
            suffix.textContent = '번';
            item.append(value, suffix);
            return item;
        }));
    }
    if (empty) empty.classList.toggle('is-hidden', numbers.length > 0);
}

async function refreshDisplay() {
    if (displayRefreshing || document.hidden) return;
    displayRefreshing = true;
    if (displayManualRefresh) {
        displaySync.textContent = '새로고침 중입니다.';
        displaySync.classList.remove('is-error');
    }
    try {
        const response = await fetch('/display/orders', {
            cache: 'no-store', signal: AbortSignal.timeout(8000)
        });
        if (!response.ok || !response.headers.get('content-type')?.includes('application/json'))
            throw new Error('주문 상태를 가져오지 못했습니다.');
        const snapshot = await response.json();
        if (!Array.isArray(snapshot.cooking) || !Array.isArray(snapshot.completed))
            throw new Error('주문 상태 형식이 올바르지 않습니다.');
        displaySession.textContent = snapshot.sessionLabel || '진행 중인 영업이 없습니다.';
        updateDisplayNumbers('cooking', snapshot.cooking);
        updateDisplayNumbers('completed', snapshot.completed);
        displaySync.textContent = displayManualRefresh
            ? '새로고침 완료'
            : '자동 갱신 중';
        displaySync.classList.remove('is-error');
    } catch (error) {
        displaySync.textContent = displayManualRefresh
            ? '새로고침 실패'
            : '연결 끊김';
        displaySync.classList.add('is-error');
    } finally {
        displayRefreshing = false;
        displayManualRefresh = false;
    }
}

window.setInterval(refreshDisplay, 3000);
document.querySelector('#display-retry')?.addEventListener('click', () => {
    displayManualRefresh = true;
    refreshDisplay();
});
document.addEventListener('visibilitychange', () => {
    if (!document.hidden) refreshDisplay();
});
