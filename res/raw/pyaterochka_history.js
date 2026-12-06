(function () {
    var targetFull='__TARGET_FULL__',targetShort='__TARGET_SHORT__';
    var text=document.body?document.body.innerText:'';
    var selector=document.querySelector('[aria-label^="Выбрать период"]');
    var dialog=document.querySelector('dialog[open]');
    if(dialog) {
        var months=Array.from(dialog.querySelectorAll('span')).filter(function(n){return /^[а-яё]+\s+\d{4}$/i.test(n.innerText.trim());});
        var label=months.find(function(n){return n.innerText.trim().toLowerCase()===targetFull;});
        if(!label) {
            // The calendar renders only months near its scroll position.
            var scroll=Array.from(dialog.querySelectorAll('*')).find(function(n){return n.clientHeight>0 && n.scrollHeight>n.clientHeight+20 && /auto|scroll/.test(getComputedStyle(n).overflowY);});
            var names=['январь','февраль','март','апрель','май','июнь','июль','август','сентябрь','октябрь','ноябрь','декабрь'];
            function monthId(value){var parts=value.trim().toLowerCase().split(/\s+/),m=names.indexOf(parts[0]);return m<0?null:Number(parts[1])*12+m;}
            var target=monthId(targetFull),known=months.map(function(n){return {id:monthId(n.innerText),text:n.innerText.trim()};}).filter(function(n){return n.id!==null;}).sort(function(a,b){return a.id-b.id;});
            if(scroll && known.length && target!==null) {
                if(target<known[0].id) {
                    if(scroll.scrollTop<=1)return JSON.stringify({ready:false,unavailablePeriod:targetFull,availableFrom:known[0].text,availableFromDate:String(Math.floor(known[0].id/12))+"-"+String(known[0].id%12+1).padStart(2,"0")+"-01"});
                    scroll.scrollTop=Math.max(0,scroll.scrollTop-scroll.clientHeight);
                } else if(target>known[known.length-1].id) {
                    scroll.scrollTop=Math.min(scroll.scrollHeight-scroll.clientHeight,scroll.scrollTop+scroll.clientHeight);
                }
            }
            return JSON.stringify({ready:false,preparing:true});
        }
        if(window.__esiChoosing!==targetFull) {
            var button=label&&label.closest('button');
            if(!button || button.disabled)return JSON.stringify({ready:false,preparing:true});
            button.click();window.__esiChoosing=targetFull;return JSON.stringify({ready:false,preparing:true});
        }
        var apply=Array.from(dialog.querySelectorAll('button')).find(function(n){return n.innerText.trim()==='Выбрать';});
        if(apply){apply.click();window.__esiChoosing='';}
        return JSON.stringify({ready:false,preparing:true});
    }
    if(selector && (selector.getAttribute('aria-label')||'').indexOf(targetShort)<0){selector.click();return JSON.stringify({ready:false,preparing:true});}
    if(!selector)return JSON.stringify({ready:false});
    var close=Array.from(document.querySelectorAll('button')).find(function(n){return n.innerText.trim()==='Закрыть';});
    if(close && text.indexOf('Важные новости кешбэка')>=0){close.click();return JSON.stringify({ready:false,preparing:true});}
    var filter=Array.from(document.querySelectorAll('button')).find(function(n){return n.innerText.trim()==='Пятёрочка';});
    if(filter && !window.__cashbackFiveFilter){window.__cashbackFiveFilter=true;filter.click();return JSON.stringify({ready:false,preparing:true});}
    var cards=Array.from(document.querySelectorAll('button')).filter(function(n){return n.innerText.trim().indexOf('Покупка в Пятёрочке')===0;});
    return JSON.stringify({ready:text.indexOf('История')>=0,count:cards.length,more:Array.from(document.querySelectorAll('button')).some(function(n){return n.innerText.trim()==='Показать ещё';})});
})()
