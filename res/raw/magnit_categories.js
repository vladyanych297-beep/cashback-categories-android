(function () {
    var text = document.body ? document.body.innerText : '';
    var isBase = function(name) { return /^базов[а-яё]*\s+к[еэ]шб[еэ]к/i.test(name.trim()); };
    function distinct(list) {
        var unique = new Map();
        list.forEach(function(item) {
            var key = item.base ? '#base' : item.name.toLowerCase().replace(/ё/g,'е').replace(/\s+/g,' ').trim();
            var old = unique.get(key);
            if (!old || (item.selected && !old.selected)) unique.set(key,item);
        });
        return Array.from(unique.values());
    }
    var next = '__NEXT_MONTH__';
    var nextTab = Array.from(document.querySelectorAll('button,[role="tab"]')).find(function(b) {
        return new RegExp('^' + next + '(?:\\s|$)', 'i').test(b.innerText.trim());
    });
    if (nextTab && !window.__esiNextMonth && !window.__esiInspectOnly) {
        window.__esiNextMonth = true; nextTab.click(); return JSON.stringify({ready: false});
    }
    var cards = Array.from(document.querySelectorAll('.cashback-card'));
    if (!cards.length) {
        var main = document.querySelector('main');
        var open = main && Array.from(main.querySelectorAll('button')).find(function(b) { return b.innerText.trim() === 'Выбрать'; });
        if (open && !window.__esiPickerOpened && !window.__esiInspectOnly) { window.__esiPickerOpened = true; open.click(); }
        if (!open) {
            var active = Array.from(document.querySelectorAll('.favorite-section-categories-item'));
            var chosen = active.map(function(card) {
                var title = card.querySelector('.favorite-section-categories-item__title');
                var rate = (card.innerText.match(/([0-9]+(?:[.,][0-9]+)?)%/) || [])[1];
                return title && rate ? {name:title.innerText.trim(), rate:Number(rate.replace(',', '.')), selected:true} : null;
            }).filter(Boolean);
            chosen.forEach(function(item) { item.base = isBase(item.name); if(item.base)item.allowsDiscounted=false; });
            chosen = distinct(chosen);
            if (chosen.length) return JSON.stringify({ready:true, readOnly:true, limit:chosen.length,
                month:'Действующие категории Магнита — __CURRENT_MONTH__', items:chosen});
        }
        return JSON.stringify({ready: false});
    }
    var seen = {}, items = [];
    cards.forEach(function(card) {
        var lines = card.innerText.split('\n').map(function(s) { return s.replace(/\s+/g, ' ').trim(); }).filter(Boolean);
        var rate = (lines.join(' ').match(/([0-9]+)%/) || [])[1];
        var name = lines.find(function(s) { return !/^[0-9]+%$/.test(s) && !/подписк/i.test(s); });
        if (!name || !rate || /подписк/i.test(lines[0] || '') || seen[name]) return;
        var box = card.querySelector('input[type="checkbox"]');
        var item={name:name, rate:Number(rate), selected:!!box && box.checked, base:isBase(name)};
        if(item.base)item.allowsDiscounted=false;
        if(/(?:в том числе|и) на товары со скидк/i.test(card.innerText)) item.allowsDiscounted=true;
        item.terms=lines.slice(1).filter(function(s){return !/^[0-9]+%$/.test(s)}).join(' ');
        seen[name] = true; items.push(item);
    });
    items = distinct(items);
    var heading = (text.match(/Выберите[^\n]+категори[^\n]*/) || [])[0] || '';
    var selected = document.querySelector('[role="tab"][aria-selected="true"]');
    if (!heading && selected) heading = 'Категории Магнита — ' + selected.innerText.trim();
    var slots = heading.match(/Выберите\s+(ещ[её]\s+)?([0-9]+)/i);
    var checked = items.filter(function(item) { return item.selected; }).length;
    return JSON.stringify({ready: items.length > 0, month: heading, items: items,
        limit:slots ? Number(slots[2]) + (slots[1] ? checked : 0) : 5});
})()
