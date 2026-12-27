(function () {
    var panel = document.querySelector('.unit-transaction-detail');
    var text = panel ? panel.innerText : '';
    var body = document.body ? document.body.innerText : '';
    if (((!panel || !window.__esiMagnitTarget || !window.__esiMagnitTarget.time || body.indexOf(text)<0) && /Не удалось загрузить данные/i.test(body)) || /Не удалось загрузить данные/i.test(text)) return JSON.stringify({ready:false, unavailable:true});
    if (!panel) return JSON.stringify({ready:false});
    // The sum container also contains quantity and unit price. Read just the first currency amount.
    function cents(value) {
        var match = (value || '').match(/(-?\d[\d \u00a0\u202f]*(?:[.,]\d{1,2})?)\s*₽/);
        return match ? Math.round(Number(match[1].replace(/[ \u00a0\u202f]/g, '').replace(',', '.')) * 100) : null;
    }
    function amount(label) {
        var match = text.match(new RegExp('(?:^|\\n)' + label + '\\s*([^\\n]*₽)', 'i'));
        return match ? cents(match[1]) : null;
    }
    var nodes = Array.from(panel.querySelectorAll('.unit-transaction-detail-product'));
    var invalid = false, itemTotal = 0;
    var items = nodes.map(function(node) {
        var title = node.querySelector('.unit-transaction-detail-product__title');
        var sum = node.querySelector('.unit-transaction-detail-product__sum');
        var value = cents(sum ? sum.innerText : '');
        var name = title ? title.innerText.trim() : '';
        if (!name || value === null || value < 0) invalid = true;
        if (value !== null) itemTotal += value;
        return {name:name, paid:value === null ? null : value / 100};
    });
    var date = text.match(/\b([0-9]{2})\.([0-9]{2})\.([0-9]{4})\b/);
    var total = amount('Итого'), base = amount('Товаров на сумму');
    var header = cents(text.split('\n')[0]);
    var expected = window.__esiMagnitTarget;
    if (expected && ((expected.time && text.indexOf(expected.time) < 0) ||
        (expected.cents !== null && expected.cents !== total && expected.cents !== header))) return JSON.stringify({ready:false});
    // Loyalty discounts may reduce the item totals; bonus redemption may reduce only the payment.
    var reference = total !== null && Math.abs(itemTotal-total) <= 1 ? total : base;
    var valid = items.length > 0 && !invalid && date && total !== null && reference !== null &&
        Math.abs(itemTotal-reference) <= 1;
    var signature = location.href + '\n' + text;
    if (!window.__esiMagnitStable || window.__esiMagnitStable.signature !== signature) {
        window.__esiMagnitStable = {signature:signature, since:Date.now()};
        return JSON.stringify({ready:false});
    }
    if (!valid || Date.now() - window.__esiMagnitStable.since < 1200) return JSON.stringify({ready:false, inconsistent:!!items.length,emptyDetail:!items.length && !!date && total!==null});
    return JSON.stringify({ready:true, schema:2, url:location.href,
        date:date[3]+'-'+date[2]+'-'+date[1], items:items, paid:total/100,
        base:(base === null ? itemTotal : base)/100, roundingCents:reference-itemTotal, saving:0});
})()
