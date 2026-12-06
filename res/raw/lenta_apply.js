(function (names) {
    if (window.__esiLentaApplied) return JSON.stringify({count:0, already:true});
    var norm=function(s){return(s||'').toLowerCase().replace(/\s+/g,' ').trim()};
    var cards=Array.from(document.querySelectorAll('.favorites-categories-list-page-category'));
    function name(card){var match=card.innerText.match(/([0-9]+(?:[.,][0-9]+)?)%\s*([^\n]+)/);return match?norm(match[2]):'';}
    function selected(card){var box=card.querySelector('input[type=checkbox]');return box?box.checked:!!card.querySelector('.select.select-active')||card.getAttribute('aria-pressed')==='true'||card.getAttribute('aria-selected')==='true'||/(?:^|[\s_-])(?:selected|checked)(?:$|[\s_-])/i.test(card.className||'');}
    if(names.length!==5 || new Set(names.map(norm)).size!==5) return JSON.stringify({count:0});
    var chosen=names.map(function(label){return cards.find(function(card){return name(card)===norm(label)})});
    if(chosen.some(function(card){return !card || card.getAttribute('aria-disabled')==='true' || (card.querySelector('input[type=checkbox]')||{}).disabled}))return JSON.stringify({count:0});
    window.__esiLentaApplied={state:"preparing"};
    // The selection order determines which categories open at the earlier loyalty levels.
    cards.forEach(function(card){if(selected(card))card.click()});
    chosen.forEach(function(card){card.click()});
    var checks=0;
    function submitWhenReady() {
        var live=Array.from(document.querySelectorAll('.favorites-categories-list-page-category')).filter(selected).map(name);
        var exact=live.length===5 && names.every(function(label){return live.indexOf(norm(label))>=0;});
        var apply=Array.from(document.querySelectorAll('button.favorites-categories-list-page-apply')).find(function(button){
            return !button.disabled && button.getAttribute('aria-disabled') !== 'true'
                && /^(?:Выбрано\s*5\s*\/\s*5|Готово)$/.test(button.innerText.trim())
                && button.getClientRects().length > 0;
        });
        if(!exact || !apply){
            if(++checks<15) setTimeout(submitWhenReady,400);
            else window.__esiLentaApplied.state="not-sent";
            return;
        }
        window.__esiLentaApplied.state="submitted";
        apply.click();
        var polls=0;
        function confirmWhenVisible(){
            var confirm=Array.from(document.querySelectorAll('[role=dialog] button, dialog[open] button')).find(function(button){
                return !button.disabled && button.getAttribute('aria-hidden')!=='true'
                    && /^(Подтвердить|Подтвердить выбор|Сохранить|Сохранить выбор)$/.test(button.innerText.trim())
                    && button.getClientRects().length>0;
            });
            if(confirm){
                window.__esiLentaApplied.state="confirmed";
                confirm.click();
            } else if(++polls<25) setTimeout(confirmWhenVisible,400);
        }
        setTimeout(confirmWhenVisible,400);
    }
    setTimeout(submitWhenReady,400);
    return JSON.stringify({count:chosen.length});
})(__NAMES__)
