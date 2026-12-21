(function () {
    var url=new URL(location.href),id=url.searchParams.get('popup_id');
    var popup=url.searchParams.get('popup');
    var inlineReceipt=!popup&&!id&&url.pathname==='/lk/history'
        && typeof window!=='undefined'&&window.__cashbackX5Receipt;
    if(!(popup==='receiptsAndPointsDetailsPopup'&&id)&&!inlineReceipt)return JSON.stringify({ready:false});
    var first=document.querySelector('h3.line-clamp-2'),panel=first;
    var datePattern=/(\d{1,2})\s+(ЯНВ|ФЕВ|МАР|АПР|МАЙ|ИЮН|ИЮЛ|АВГ|СЕНТ|ОКТ|НОЯ|ДЕК)[^\n]*/;
    for(;panel&&panel.tagName!=='BODY';panel=panel.parentElement)if(datePattern.test(panel.innerText)&&panel.innerText.indexOf('Итого')>=0)break;
    if(!panel||panel.tagName==='BODY')return JSON.stringify({ready:false});
    var text=panel.innerText,dm=text.match(datePattern),months={ЯНВ:1,ФЕВ:2,МАР:3,АПР:4,МАЙ:5,ИЮН:6,ИЮЛ:7,АВГ:8,СЕНТ:9,ОКТ:10,НОЯ:11,ДЕК:12};
    var date=dm?'__HISTORY_YEAR__'+'-'+String(months[dm[2]]).padStart(2,'0')+'-'+String(Number(dm[1])).padStart(2,'0'):'';
    if(inlineReceipt){
        // Some X5 receipts open without changing the URL. Match the visible receipt to the clicked card.
        var timestamp=/\b(\d{1,2})\s+(ЯНВ|ФЕВ|МАР|АПР|МАЙ|ИЮН|ИЮЛ|АВГ|СЕНТ|ОКТ|НОЯ|ДЕК)[А-ЯЁ]*\s*,?\s*(\d{1,2}:\d{2})/i;
        var expected=inlineReceipt.text.match(timestamp),actual=dm&&dm[0].match(timestamp);
        if(!expected||!actual||Number(expected[1])!==Number(actual[1])
                ||expected[2].toUpperCase()!==actual[2].toUpperCase()||expected[3]!==actual[3]){
            return JSON.stringify({ready:false});
        }
        id='inline:'+date+':'+encodeURIComponent(inlineReceipt.text)+':'+inlineReceipt.occurrence;
    }
    // Reject a stale modal while the next receipt is opening.
    if(/^\d{6}/.test(id)&&id.slice(0,6)!==date.slice(2).replace(/-/g,''))return JSON.stringify({ready:false});
    function cents(value){
        var s=value.replace(/[\u00a0\u202f]/g,' ').trim(),m=s.match(/([\d ]+)[.,](\d{2})\s*₽/);
        if(m)return Number(m[1].replace(/ /g,''))*100+Number(m[2]);
        m=s.match(/([\d ]+?)\s+(\d{2})\s*₽/);
        return m?Number(m[1].replace(/ /g,''))*100+Number(m[2]):null;
    }
    var valid=true,items=Array.from(panel.querySelectorAll('h3.line-clamp-2')).map(function(n){
        var row=n.parentElement.parentElement.parentElement;
        var sum=row.querySelector('h3.whitespace-nowrap'),paid=sum?cents(sum.innerText):null;
        if(paid===null)valid=false;
        return {name:n.innerText.trim(),paid:paid===null?0:paid/100};
    });
    var totalText=text.split('Итого')[1]||'',total=cents(totalText),sum=items.reduce(function(a,n){return a+Math.round(n.paid*100);},0);
    return JSON.stringify({ready:valid&&!!date&&items.length>0&&total!==null,url:'pyaterochka:'+id,date:date,items:items,
        paid:total===null?0:total/100,lineTotal:sum/100,lineRoundingCents:total===null?0:total-sum,schema:2,base:0,saving:0});
})()
