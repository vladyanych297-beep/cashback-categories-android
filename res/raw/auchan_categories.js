(function () {
    var api = window.__esiAuchan;
    var heading = Array.from(document.querySelectorAll('h1,h2,h3')).map(api.text).find(function (s) { return /^(?:Выберите\s+\d+\s+категори[июй]+|Ваши\s+категории)\s+на\s+/i.test(s); }) || '';
    var match = heading.match(/^(?:Выберите\s+(\d+)\s+категори[июй]+|Ваши\s+категории)\s+на\s+(январь|февраль|март|апрель|май|июнь|июль|август|сентябрь|октябрь|ноябрь|декабрь)(?:\s+(\d{4}))?$/i);
    if (!match) return JSON.stringify({ready:false,readOnly:true,month:'',items:[]});
    var body = api.norm(document.body.innerText);
    var cap = body.match(/Максимальная сумма начисления по акции\s+(\d+(?:[.,]\d+)?)\s+экспресс-баллов на одну покупку по каждой категории/i);
    var expiry = body.match(/действуют в течение\s+(\d+)\s+дней с момента активации/i);
    if (!cap || !expiry) return JSON.stringify({ready:false,readOnly:true,month:'',items:[]});
    var limit = Number(cap[1].replace(',', '.'));
    var terms = cap[0] + '. Экспресс-баллы ' + expiry[0] + '.';
    var saved = !match[1];
    var cards = Array.from(document.querySelectorAll(saved ? 'div[class*="styles_myCategoryItem_category__"]' : 'button[class*="styles_myCategoriesForm_button__"]'));
    var items = cards.map(function (card) {
        var label = api.text(card), rate = label.match(/\s+(\d+(?:[.,]\d+)?)\s*%$/), box = card.querySelector('input[type="checkbox"]');
        if (!rate || (!saved && !box)) return null;
        return {name:label.slice(0,rate.index).trim(), rate:Number(rate[1].replace(',', '.')), selected:saved || box.checked, id:box ? box.value : '',
            capPerReceipt:limit, expiresDays:Number(expiry[1]), eligibilityUnverified:true, terms:terms};
    }).filter(Boolean);
    var now = new Date(), inferredYear = now.getFullYear();
    if (!match[3] && now.getMonth() === 11 && match[2].toLowerCase() === 'январь') inferredYear++;
    var year = match[3] || String(inferredYear);
    return JSON.stringify({ready:items.length > 0 && items.length === cards.length, readOnly:saved || cards.length === 0 || cards.every(function (n) { return n.disabled; }),
        month:match[2] + ' ' + year, limit:saved ? items.length : Number(match[1]), items:items});
})();
