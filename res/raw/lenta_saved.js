(function (expectedMonth) {
    var panel = document.querySelector('.lu-loyalty-favorite-categories .lu-loyalty-months');
    if (!panel) return JSON.stringify({ready: false});
    var month = function (tab) { return tab.innerText.trim().toLowerCase(); };
    var tab = Array.from(panel.querySelectorAll('.tab')).find(function (node) { return month(node) === expectedMonth; });
    if (!tab) return JSON.stringify({ready: false});
    if (!tab.classList.contains('active')) {
        tab.click();
        return JSON.stringify({ready: false});
    }
    var items = Array.from(panel.querySelectorAll('.favorite-category__info-title')).map(function (title) {
        var match = title.innerText.trim().match(/^[0-9]+(?:[.,][0-9]+)?%\s+(.+)$/);
        return match ? {name: match[1], selected: true} : null;
    }).filter(Boolean);
    return JSON.stringify({ready: items.length === 5, month: month(tab), items: items, readOnly: true});
})(__MONTH__)
