(function () {
    var cards = Array.from(document.querySelectorAll('.unit-transaction-list-item')).filter(function(n) { return n.innerText.indexOf('Покупка') === 0; });
    var index = __INDEX__, today = '__TODAY__';
    function parse(card) {
        var text = card.innerText, value = text.match(/([0-9][0-9 \u00a0\u202f]*(?:[.,][0-9]{1,2})?)\s*₽/);
        var time = (text.match(/[0-9]{2}:[0-9]{2}/) || [''])[0];
        var match = text.match(/([0-9]{1,2})\s+([а-яё]+)/i), date = '';
        var stems = ['январ','феврал','март','апрел','ма','июн','июл','август','сентябр','октябр','ноябр','декабр'];
        if (match) {
            var month = stems.findIndex(function(stem) { return match[2].toLowerCase().indexOf(stem) === 0; }) + 1;
            var year = Number((text.match(/\b20[0-9]{2}\b/) || [today.slice(0,4)])[0]);
            if (!/\b20[0-9]{2}\b/.test(text) && month > Number(today.slice(5,7))) year--;
            if (month) date = year + '-' + String(month).padStart(2,'0') + '-' + match[1].padStart(2,'0');
        }
        if (/сегодня/i.test(text)) date = today;
        if (/вчера/i.test(text)) { var yesterday = new Date(today+'T12:00:00Z'); yesterday.setUTCDate(yesterday.getUTCDate()-1); date = yesterday.toISOString().slice(0,10); }
        if (!value || !date || !time) return null;
        var cents = Math.round(Number(value[1].replace(/[ \u00a0\u202f]/g,'').replace(',','.'))*100);
        return {date:date, time:time, cents:cents, key:date+'T'+time+':'+cents};
    }
    var row = cards[index] && parse(cards[index]);
    if (!row) return JSON.stringify({});
    var occurrence = 0;
    var unique = cards.filter(function(card){var r=parse(card);return r&&r.key===row.key;}).length===1;
    for (var i=0;i<index;i++) { var previous=parse(cards[i]); if (previous && previous.key===row.key) occurrence++; }
    return JSON.stringify({schema:2, url:'magnit-summary:'+row.key+':'+occurrence, date:row.date,
        paid:row.cents/100, items:[], detailUnavailable:true,cacheable:unique});
})()
