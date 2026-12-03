const workspaceShell = document.querySelector('.workspace-shell');
const workspaceTrigger = document.querySelector('.workspace-menu-trigger');
const workspaceSidebar = document.querySelector('.workspace-sidebar');
const workspaceBackdrop = document.querySelector('.workspace-sidebar-backdrop');
const workspaceFrame = document.querySelector('#workspace-view');
const topbarToggle = document.querySelector('.workspace-topbar-toggle');
const topbar = document.querySelector('#workspace-topbar');
const compactWorkspace = window.matchMedia('(max-width: 799px)');
const workspaceTabs = [...document.querySelectorAll('.workspace-links a[data-tab]')];
let sidebarOpen = !compactWorkspace.matches;
const workspaceClock = document.querySelector('.workspace-clock');
const printerDialog = document.querySelector('#printer-status-dialog');
document.querySelector('.workspace-printer-status').addEventListener('click', () => printerDialog.showModal());
document.querySelector('.printer-status-close').addEventListener('click', () => printerDialog.close());
const workspaceDateFormat = new Intl.DateTimeFormat('ko-KR', {
    timeZone: 'Asia/Seoul', month: 'numeric', day: 'numeric', weekday: 'short'
});
const workspaceTimeFormat = new Intl.DateTimeFormat('ko-KR', {
    timeZone: 'Asia/Seoul', hour: 'numeric', minute: '2-digit', hour12: true
});

function updateWorkspaceClock() {
    const now = new Date();
    const date = Object.fromEntries(workspaceDateFormat.formatToParts(now)
        .filter(part => part.type !== 'literal').map(part => [part.type, part.value]));
    const time = Object.fromEntries(workspaceTimeFormat.formatToParts(now)
        .filter(part => part.type !== 'literal').map(part => [part.type, part.value]));
    workspaceClock.querySelector('.workspace-clock-date').textContent =
        `${date.month}.${date.day}. (${date.weekday})`;
    workspaceClock.querySelector('.workspace-clock-time').textContent =
        `${time.dayPeriod} ${time.hour}:${time.minute}`;
    workspaceClock.dateTime = now.toISOString();
}

updateWorkspaceClock();
window.setInterval(updateWorkspaceClock, 15000);

function setSidebar(open, restoreFocus = false) {
    sidebarOpen = open;
    workspaceShell.classList.toggle('is-sidebar-closed', !open);
    workspaceShell.classList.toggle('is-sidebar-open', open);
    workspaceTrigger.setAttribute('aria-expanded', String(open));
    workspaceTrigger.setAttribute('aria-label', open ? '운영 메뉴 닫기' : '운영 메뉴 열기');
    workspaceSidebar.inert = !open;
    if (open && compactWorkspace.matches) workspaceSidebar.querySelector('a')?.focus();
    if (!open && restoreFocus) workspaceTrigger.focus();
}

function setTopbar(open) {
    workspaceShell.classList.toggle('is-topbar-collapsed', !open);
    topbarToggle.setAttribute('aria-expanded', String(open));
    topbarToggle.setAttribute('aria-label', open ? '상단 바 접기' : '상단 바 펼치기');
    topbar.inert = !open;
    if (!open && compactWorkspace.matches) setSidebar(false);
    try { localStorage.setItem('workspaceTopbarOpen', String(open)); } catch (error) { /* Storage may be unavailable. */ }
}

topbarToggle.addEventListener('click', () => setTopbar(topbarToggle.getAttribute('aria-expanded') !== 'true'));

function selectTab(tab, navigate = true) {
    const selected = workspaceTabs.find(link => link.dataset.tab === tab);
    if (!selected) return;
    workspaceTabs.forEach(link => {
        const active = link === selected;
        link.classList.toggle('is-current', active);
        if (active) link.setAttribute('aria-current', 'page');
        else link.removeAttribute('aria-current');
    });
    workspaceShell.dataset.selectedTab = tab;
    if (navigate) {
        workspaceFrame.src = selected.dataset.frameSrc;
        window.history.pushState({ tab }, '', selected.href);
    }
    if (compactWorkspace.matches) setSidebar(false, navigate);
}

function tabForPath(path) {
    if (/^\/sessions\/\d+\/orders$/.test(path)) return 'order';
    if (path === '/order-history' || /^\/sessions\/\d+\/receipts$/.test(path)) return 'history';
    if (/^\/sessions\/\d+\/dashboard$/.test(path) || path === '/sales') return 'sales';
    if (path.startsWith('/camps') || path.startsWith('/rounds')) return 'camps';
    if (path.startsWith('/menus')) return 'menus';
    if (path.startsWith('/inventory')) return 'inventory';
    if (path.startsWith('/kitchen')) return 'kitchen';
    if (path.startsWith('/display')) return 'display';
    return null;
}

workspaceTrigger.addEventListener('click', () => setSidebar(!sidebarOpen, true));
workspaceBackdrop.addEventListener('click', () => setSidebar(false, true));
compactWorkspace.addEventListener('change', () => setSidebar(!compactWorkspace.matches));
document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && sidebarOpen && compactWorkspace.matches) setSidebar(false, true);
});

workspaceTabs.forEach(link => link.addEventListener('click', event => {
    if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    if (link.dataset.tab === workspaceShell.dataset.selectedTab) {
        if (compactWorkspace.matches) setSidebar(false, true);
        return;
    }
    selectTab(link.dataset.tab);
}));

workspaceFrame.addEventListener('load', () => {
    try {
        const path = workspaceFrame.contentWindow.location.pathname;
        if (path === '/login') {
            window.location.assign('/login');
            return;
        }
        const tab = tabForPath(path);
        if (!tab) return;
        selectTab(tab, false);
        window.history.replaceState({ tab }, '', `/workspace?tab=${tab}`);
    } catch (error) {
        console.warn('운영 화면 주소를 확인하지 못했습니다.', error);
    }
});

window.addEventListener('popstate', () => {
    const tab = new URLSearchParams(window.location.search).get('tab') || 'order';
    const link = workspaceTabs.find(candidate => candidate.dataset.tab === tab);
    if (!link) return;
    workspaceFrame.src = link.dataset.frameSrc;
    selectTab(tab, false);
});

setSidebar(sidebarOpen);
let savedTopbarOpen = true;
try { savedTopbarOpen = localStorage.getItem('workspaceTopbarOpen') !== 'false'; } catch (error) { /* Storage may be unavailable. */ }
setTopbar(savedTopbarOpen);
selectTab(workspaceShell.dataset.selectedTab, false);
