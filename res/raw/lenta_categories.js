(function () {
    var text = document.body ? document.body.innerText : '';
    var normalized = text.replace(/\s+/g, ' ').trim();
    var headingMatch = normalized.match(/(?:Выберите\s+5\s+категорий\s+к[еэ]шб[еэ]ка\s+на|(?:Ваши\s+|Выбранные\s+|Действующие\s+)?Категории(?:\s+к[еэ]шб[еэ]ка)?\s+(?:на|в))\s+(?:январ[ьяе]|феврал[ьяе]|март[ае]?|апрел[ьяе]|ма[йяе]|июн[ьяе]|июл[ьяе]|август[ае]?|сентябр[ьяе]|октябр[ьяе]|ноябр[ьяе]|декабр[ьяе])(?![а-яё])(?:\s+20\d{2})?/i);
    var heading = headingMatch ? headingMatch[0] : '';
    var closed = /(?:категории\s+(?:уже\s+)?выбраны|вы\s+(?:уже\s+)?выбрали\s+категории|выбор\s+(?:категорий\s+)?(?:закрыт|недоступен)|возвращайтесь\s+позже)/i.test(text);
    var cards = Array.from(document.querySelectorAll('.favorites-categories-list-page-category'));
    var picker = /^Выберите\s+5/i.test(heading) && !closed;
    var items = cards.map(function (card) {
        var match = card.innerText.match(/([0-9]+(?:[.,][0-9]+)?)%\s*([^\n]+)/);
        if (!match) return null;
        var box = card.querySelector('input[type="checkbox"]');
        var selected = box ? box.checked : !!card.querySelector('.select.select-active') || card.getAttribute('aria-pressed') === 'true' || card.getAttribute('aria-selected') === 'true' || /(?:^|[\s_-])(?:selected|checked)(?:$|[\s_-])/i.test(card.className || '');
        return {name: match[2].trim(), rate: Number(match[1].replace(',', '.')), selected: !!selected};
    }).filter(Boolean);
    // A locked page may show only the five active categories, without checkbox controls.
    if (!picker && closed && items.length === 5) items.forEach(function (item) { item.selected = true; });
    return JSON.stringify({ready: items.length > 0, month: heading, items: items, limit: 5, readOnly: !picker});
})()
