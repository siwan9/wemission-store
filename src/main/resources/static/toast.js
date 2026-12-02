document.querySelectorAll('.flash-toast').forEach(toast => {
    const isError = toast.textContent.trim().startsWith('처리하지 못했습니다:');
    if (isError) {
        toast.classList.add('is-error');
        toast.setAttribute('role', 'alert');
    }

    setTimeout(() => {
        toast.classList.add('is-hiding');
        setTimeout(() => toast.remove(), 250);
    }, isError ? 6000 : 4000);
});
