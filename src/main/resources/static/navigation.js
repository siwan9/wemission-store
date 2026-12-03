const menuTrigger = document.querySelector('.app-menu-trigger');
const menuPanel = document.querySelector('.app-menu-panel');
const menuBackdrop = document.querySelector('.app-menu-backdrop');
const menuClose = document.querySelector('.app-menu-close');

if (menuTrigger && menuPanel && menuBackdrop && menuClose) {
    const path = window.location.pathname;
    const currentRoute = path === '/' || /^\/sessions\/\d+\/orders$/.test(path) ? 'order'
        : path === '/order-history' || /^\/sessions\/\d+\/receipts$/.test(path) ? 'history'
        : path.startsWith('/camps') || path.startsWith('/rounds') ? 'camps'
        : path === '/sales' || /^\/sessions\/\d+\/dashboard$/.test(path) ? 'sales'
        : path.startsWith('/menus') ? 'menus'
        : path.startsWith('/inventory') ? 'inventory'
        : path.startsWith('/kitchen') ? 'kitchen'
        : path.startsWith('/display') ? 'display'
        : null;
    menuPanel.querySelector(`[data-nav-route="${currentRoute}"]`)?.setAttribute('aria-current', 'page');

    function openMenu() {
        menuPanel.inert = false;
        menuPanel.setAttribute('aria-hidden', 'false');
        menuTrigger.setAttribute('aria-expanded', 'true');
        menuTrigger.setAttribute('aria-label', '메뉴 닫기');
        document.body.classList.add('app-navigation-open');
        menuClose.focus();
    }

    function closeMenu() {
        document.body.classList.remove('app-navigation-open');
        menuTrigger.setAttribute('aria-expanded', 'false');
        menuTrigger.setAttribute('aria-label', '메뉴 열기');
        menuPanel.inert = true;
        menuPanel.setAttribute('aria-hidden', 'true');
        menuTrigger.focus();
    }

    menuTrigger.addEventListener('click', () => {
        if (document.body.classList.contains('app-navigation-open')) closeMenu();
        else openMenu();
    });
    menuBackdrop.addEventListener('click', closeMenu);
    menuClose.addEventListener('click', closeMenu);

    document.addEventListener('keydown', event => {
        if (!document.body.classList.contains('app-navigation-open')) return;
        if (event.key === 'Escape') {
            event.preventDefault();
            closeMenu();
            return;
        }
        if (event.key !== 'Tab') return;

        const focusable = [...menuPanel.querySelectorAll('a[href], button:not([disabled])')];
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
}
