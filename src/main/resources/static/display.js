const displaySession = document.querySelector('#display-session');
const displaySync = document.querySelector('#display-sync');
let displayRefreshing = false;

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
    empty.classList.toggle('is-hidden', numbers.length > 0);
}

async function refreshDisplay() {
    if (displayRefreshing || document.hidden) return;
    displayRefreshing = true;
    try {
        const response = await fetch('/display/orders', { cache: 'no-store' });
        if (!response.ok || !response.headers.get('content-type')?.includes('application/json'))
            throw new Error('주문 상태를 가져오지 못했습니다.');
        const snapshot = await response.json();
        if (!Array.isArray(snapshot.cooking) || !Array.isArray(snapshot.completed))
            throw new Error('주문 상태 형식이 올바르지 않습니다.');
        displaySession.textContent = snapshot.sessionLabel || '진행 중인 영업이 없습니다.';
        updateDisplayNumbers('cooking', snapshot.cooking);
        updateDisplayNumbers('completed', snapshot.completed);
        if (displaySync.textContent !== '주문 상태를 자동으로 갱신하고 있습니다.')
            displaySync.textContent = '주문 상태를 자동으로 갱신하고 있습니다.';
        displaySync.classList.remove('is-error');
    } catch (error) {
        if (displaySync.textContent !== '연결을 확인하고 있습니다. 마지막으로 받은 번호를 표시합니다.')
            displaySync.textContent = '연결을 확인하고 있습니다. 마지막으로 받은 번호를 표시합니다.';
        displaySync.classList.add('is-error');
    } finally {
        displayRefreshing = false;
    }
}

window.setInterval(refreshDisplay, 3000);
document.addEventListener('visibilitychange', () => {
    if (!document.hidden) refreshDisplay();
});
