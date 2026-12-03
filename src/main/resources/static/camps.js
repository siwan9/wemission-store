const createDialog = document.querySelector('#camp-create-dialog');

document.querySelector('.camp-create-open').addEventListener('click', () => createDialog.showModal());
document.querySelector('.camp-create-close').addEventListener('click', () => createDialog.close());
createDialog.addEventListener('click', event => {
    if (event.target === createDialog) createDialog.close();
});

const target = document.getElementById(decodeURIComponent(location.hash.slice(1)));
if (target) {
    const camp = target.closest('.camp-overview');
    if (camp) camp.open = true;
}
