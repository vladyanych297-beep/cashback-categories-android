(function (current, names) {
    var api = window.__esiAuchan, unique = new Set(names.map(api.norm));
    if (window.__esiAuchanApplied || window.__esiAuchanQueued) return JSON.stringify({queued:true,repeated:true});
    if (!current.ready || current.readOnly || !current.month || unique.size !== names.length || names.length !== current.limit) return JSON.stringify({error:'Проверьте период и выберите точное число категорий.'});
    var cards = Array.from(document.querySelectorAll('button[class*="styles_myCategoriesForm_button__"]'));
    var entries = cards.map(function (card) {
        var label = api.text(card), rate = label.match(/\s+(\d+(?:[.,]\d+)?)\s*%$/);
        return {node:card, name:rate ? label.slice(0,rate.index).trim() : '', rate:rate ? Number(rate[1].replace(',', '.')) : 0, box:card.querySelector('input[type="checkbox"]')};
    });
    var targets = names.map(function (name) { return entries.filter(function (e) { return e.name === name && e.box && !e.box.disabled && !e.node.disabled; }); });
    if (targets.some(function (found) { return found.length !== 1; })) return JSON.stringify({error:'Список категорий изменился. Обновите его.'});
    if (targets.some(function (found) { return !current.items.some(function (c) { return c.name === found[0].name && c.rate === found[0].rate; }); })) return JSON.stringify({error:'Ставки изменились. Обновите категории.'});
    var caption = Array.from(document.querySelectorAll('h1,h2,h3')).map(api.text).find(function (s) { return /^Выберите\s+\d+\s+категори[июй]+\s+на\s+/i.test(s); });
    var changed = 0;
    [false, true].forEach(function (wanted) {
        entries.forEach(function (e) {
            if (e.box && !e.box.disabled && !e.node.disabled && unique.has(e.name) === wanted && e.box.checked !== wanted) {
                e.box.click();
                changed++;
            }
        });
    });
    window.__esiAuchanQueued = true;
    window.__esiAuchanSave = {state:'preparing'};
    var polls = 0;
    function submitWhenReady() {
        if (window.__esiAuchanApplied) return;
        var nowCaption = Array.from(document.querySelectorAll('h1,h2,h3')).map(api.text).find(function (s) { return /^Выберите\s+\d+\s+категори[июй]+\s+на\s+/i.test(s); });
        if (caption !== nowCaption) { window.__esiAuchanSave.state = 'not-sent'; return; }
        var selected = Array.from(document.querySelectorAll('button[class*="styles_myCategoriesForm_button__"]')).filter(function (card) { var b=card.querySelector('input[type="checkbox"]');return b&&b.checked; }).map(function (card) { return api.text(card).replace(/\s+\d+(?:[.,]\d+)?\s*%$/, ''); });
        var submit = document.querySelector('button[class*="styles_myCategoriesForm_submitButton__"]');
        if (selected.length !== names.length || selected.some(function (name) { return !unique.has(name); }) || !submit || submit.disabled) {
            if (++polls < 12) setTimeout(submitWhenReady, 400);
            else window.__esiAuchanSave.state = 'not-sent';
            return;
        }
        window.__esiAuchanApplied = true;
        window.__esiAuchanSave.state = 'awaiting-confirmation';
        submit.click();
        var confirmationPolls = 0;
        function confirmWhenReady() {
            var confirm = document.querySelector('[role="dialog"] button[class*="styles_myCategoriesPopup_button__"]');
            if (!confirm || confirm.disabled) {
                if (++confirmationPolls < 15) setTimeout(confirmWhenReady, 400);
                else window.__esiAuchanSave.state = 'not-sent';
                return;
            }
            var dialog = confirm.closest('[role="dialog"]');
            var lines = dialog.innerText.split('\n').map(api.norm).filter(Boolean);
            var actual = new Map();
            for (var i = 1; i + 1 < lines.length - 1; i += 2) {
                var rate = lines[i + 1].match(/^(\d+(?:[.,]\d+)?)\s*%$/);
                if (rate) actual.set(lines[i], Number(rate[1].replace(',', '.')));
            }
            if (lines[0] !== 'Выбранные категории' || api.text(confirm) !== 'Подтвердить' ||
                    lines.length !== names.length * 2 + 2 || actual.size !== names.length ||
                    targets.some(function (found) { return actual.get(found[0].name) !== found[0].rate; }) ||
                    caption !== Array.from(document.querySelectorAll('h1,h2,h3')).map(api.text).find(function (s) { return /^Выберите\s+\d+\s+категори[июй]+\s+на\s+/i.test(s); })) {
                window.__esiAuchanSave.state = 'not-sent';
                return;
            }
            window.__esiAuchanSave.state = 'submitted';
            confirm.click();
        }
        setTimeout(confirmWhenReady, 400);
    }
    setTimeout(submitWhenReady, 400);
    return JSON.stringify({queued:true,count:changed});
})(__CATEGORIES__, __NAMES__);
