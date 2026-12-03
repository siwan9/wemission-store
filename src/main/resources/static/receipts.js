const copies = document.querySelector('#receipt-list-copies');
const savedCopies = localStorage.getItem('receiptCopies');
if (savedCopies && savedCopies !== '0' && [...copies.options].some(option => option.value === savedCopies))
    copies.value = savedCopies;
copies.addEventListener('change', () => localStorage.setItem('receiptCopies', copies.value));
document.querySelectorAll('.receipt-reprint').forEach(link => {
    link.addEventListener('click', event => {
        event.preventDefault();
        const url = new URL(link.href);
        url.searchParams.set('copies', copies.value);
        url.searchParams.set('autoPrint', 'true');
        document.querySelector('.receipt-print-frame')?.remove();
        const printFrame = document.createElement('iframe');
        printFrame.className = 'receipt-print-frame';
        printFrame.title = '주문 영수증 인쇄';
        printFrame.src = url.toString();
        document.body.append(printFrame);
    });
});
