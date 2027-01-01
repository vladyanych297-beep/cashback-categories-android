(function () {
    var api = window.__esiAuchan, expected = window.__esiAuchanExpected;
    var dialog = Array.from(document.querySelectorAll('[role="dialog"]')).find(function (n) { return /чек\s*№/i.test(api.text(n)); });
    if (!dialog || !expected) return JSON.stringify({ready:false});
    var header = api.text(dialog.querySelector('header')), identity = header.match(/чек\s*№\s*(\d+),\s*касса\s*№\s*(\d+)/i);
    var info = Array.from(dialog.querySelectorAll('[class*="styles_purchaseDetailTopInfo__"] li'));
    var dateText = info.map(api.text).find(function (s) { return s.indexOf('Дата и время покупки') === 0; }) || '';
    var date = dateText.match(/(\d{1,2})\s+(января|февраля|марта|апреля|мая|июня|июля|августа|сентября|октября|ноября|декабря)\s+(\d{4}),\s*((?:[01]?\d|2[0-3]):[0-5]\d)(?!\d)/i);
    var months = ['января','февраля','марта','апреля','мая','июня','июля','августа','сентября','октября','ноября','декабря'];
    if (date) date[4] = date[4].padStart(5, "0");
    var stamp = date ? api.iso(date[1], months.indexOf(date[2].toLowerCase()) + 1, date[3]) : '';
    if (!identity || !date || !stamp || expected.number !== identity[1] || expected.date !== stamp || expected.time !== date[4]) return JSON.stringify({ready:false});
    var totals = Array.from(dialog.querySelectorAll('[class*="styles_purchaseDetailMainInfo__"] li'));
    var total = totals.find(function (n) {
        return api.text(n.querySelector('p')) === 'Сумма';
    });
    var paid = api.money(api.text(total)), nodes = Array.from(dialog.querySelectorAll('article[class*="styles_puchaseProductCard__"]'));
    var title = api.text(dialog.querySelector('[class*="styles_purchaseDetailPopup_productsTitle__"]')).match(/^(\d+)\s+товар/);
    if (paid === null || Math.abs(paid - Math.round(expected.paid * 100)) > 1 || !title || nodes.length !== Number(title[1]) || nodes.length !== expected.itemsCount) return JSON.stringify({ready:false});
    var invalid = false, sum = 0;
    var items = nodes.map(function (node) {
        var name = api.text(node.querySelector('[class*="styles_puchaseProductCard_nameText__"]'));
        var id = node.getAttribute('gima_id') || node.getAttribute('data-gima-id') || '';
        if (!name || /^товар без названия$/i.test(name)) {
            name = '';
            var label = node.querySelector('[class*="styles_puchaseProductCard_name__"]');
            var image = node.querySelector('img[alt]');
            var link = node.querySelector('a[title]');
            var candidates = [label && (label.innerText || label.textContent), image && image.alt, link && link.title];
            candidates.some(function(raw) {
                var value = String(raw||'').split(/\n|·/)[0].replace(/\s+/g,' ').trim();
                if (!/[а-яёa-z]{2}/i.test(value) || /₽|^товар без названия|^фото|^изображение|^нет фото|^артикул/i.test(value)) return false;
                name = value; return true;
            });
        }
        var right = node.querySelector('[class*="styles_puchaseProductCard_alignRight__"]');
        var cents = api.money(api.text(right && right.querySelector('[class*="styles_price__"]')));
        var qtyText = api.text(node.querySelector('[class*="styles_puchaseProductCard_name__"]'));
        var qty = qtyText.match(/·\s*(\d+(?:[.,]\d+)?)\s*(?:шт|кг|г|л|мл)/);
        if (cents === null || cents < 0) { invalid = true; cents = 0; }
        sum += cents;
        return {name:name || 'Товар без названия', paid:cents / 100, quantity:qty ? Number(qty[1].replace(',', '.')) : 1,
            cashbackEligible:!!name, productId:id};
    });
    // Product lines are listed before the receipt-level redemption of loyalty points.
    var redemptions = totals.map(api.text).filter(function (value) { return /^Списано баллов(?:\s|$)/i.test(value); });
    var redemption = redemptions.length === 1
        ? redemptions[0].match(/^Списано баллов\s+[-−]\s*(\d[\d ]*(?:[.,]\d{1,2})?)$/i) : null;
    var redeemed = redemption ? api.money(redemption[1] + ' ₽') : 0;
    var difference = sum - paid;
    if (invalid || (Math.abs(difference) > 1 && !(redeemed > 0 && Math.abs(difference - redeemed) <= 1))) {
        return JSON.stringify({ready:false,unavailable:true});
    }
    var address = info.map(api.text).find(function (s) { return s.indexOf('Адрес магазина') === 0; }) || '';
    return JSON.stringify({ready:true, schema:2, date:stamp, paid:paid / 100, items:items, roundingCents:paid-sum,
        url:'auchan:receipt:' + stamp + ':' + date[4] + ':' + identity[2] + ':' + identity[1] + ':' + encodeURIComponent(address)});
})();
