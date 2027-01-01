(function () {
    var norm = function (s) { return String(s || '').replace(/[\s\u00a0\u202f]+/g, ' ').trim(); };
    var text = function (n) { return n ? norm(n.innerText || n.textContent) : ''; };
    var money = function (s) {
        var m = norm(s).match(/(?:^|\s)(\d[\d ]*(?:[.,]\d{1,2})?)\s*₽/);
        if (!m) return null;
        var value = Number(m[1].replace(/ /g, '').replace(',', '.'));
        return Number.isFinite(value) ? Math.round(value * 100) : null;
    };
    var iso = function (day, month, year) {
        var d = new Date(Number(year), Number(month) - 1, Number(day));
        if (d.getFullYear() !== Number(year) || d.getMonth() + 1 !== Number(month) || d.getDate() !== Number(day)) return '';
        return String(year) + '-' + String(month).padStart(2, '0') + '-' + String(day).padStart(2, '0');
    };
    var limits = function () {
        var today = new Date(), start = new Date(today.getFullYear(), today.getMonth(), today.getDate());
        start.setDate(start.getDate() - 89);
        return {start: iso(start.getDate(), start.getMonth() + 1, start.getFullYear()), end: iso(today.getDate(), today.getMonth() + 1, today.getFullYear())};
    };
    var history = function () {
        return Array.from(document.querySelectorAll('[class*="styles_purchaseItem__"]')).map(function (card) {
            var value = text(card), no = value.match(/^Покупка,\s*Чек\s*№\s*(\d+)/i);
            var date = value.match(/от\s+(\d{2})\.(\d{2})\.(\d{4}),\s*((?:[01]?\d|2[0-3]):[0-5]\d)(?!\d)/);
            var count = value.match(/(?:^|\s)(\d+)\s+товар/), paid = money(text(card.querySelector('[class*="styles_price__"]')));
            if (!no || !date || paid === null) return null;
            if (date) date[4] = date[4].padStart(5, "0");
            var stamp = iso(date[1], date[2], date[3]);
            if (!stamp) return null;
            var store = value.match(/Магазин:\s*(.+)$/);
            return {node:card, number:no[1], date:stamp, time:date[4], paid:paid / 100, itemsCount:count ? Number(count[1]) : 0,
                url:'auchan:list:' + stamp + ':' + date[4] + ':' + no[1] + ':' + encodeURIComponent(store ? store[1] : '')};
        }).filter(Boolean);
    };
    var activeHistory = function () { var range = limits(); return history().filter(function (r) { return r.date >= range.start && r.date <= range.end; }); };
    window.__esiAuchan = {norm:norm, text:text, money:money, iso:iso, limits:limits, history:history, activeHistory:activeHistory};
})();
