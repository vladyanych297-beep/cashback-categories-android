(function () {
    if (!document.body || document.readyState === 'loading') return 'waiting';
    function visible(n) { var r=n.getBoundingClientRect(),s=getComputedStyle(n);return r.width>0&&r.height>0&&s.display!=='none'&&s.visibility!=='hidden'; }
    function label(n) { return String(n.innerText||n.getAttribute('aria-label')||n.title||'').replace(/\s+/g,' ').trim().toLowerCase().replace(/ё/g,'е'); }
    var fields=Array.from(document.querySelectorAll('input')).filter(visible).filter(function(n){
        var type=String(n.type||'text').toLowerCase(),hint=[n.name,n.id,n.placeholder,n.autocomplete,n.getAttribute('aria-label')].join(' ').toLowerCase();
        return String(n.inputMode||'').toLowerCase()==='tel' || /^(tel|password|email)$/.test(type) || (!/^(hidden|checkbox|radio|submit|button|search)$/.test(type) && /phone|mobile|телефон|password|пароль|email|e-mail|почт|one-time-code|sms|смс|otp|код/.test(hint));
    });
    // Never press a submit button or request a code when an entry form is already open.
    if (fields.length || window.__esiLoginEntryClicked) return 'ready';
    var controls=Array.from(document.querySelectorAll('button,a,[role="button"]')).filter(visible).filter(function(n){return !n.disabled&&n.getAttribute('aria-disabled')!=='true';});
    var host=typeof location==='undefined'?'':location.hostname;
    if (host==='magnit.ru' && !window.__esiLoginLocationDismissed && /Выберите магазин или\s+адрес/i.test(document.body.innerText||'')) {
        var later=controls.find(function(n){return label(n)==='не сейчас';});
        if(later){window.__esiLoginLocationDismissed=true;later.click();return 'waiting';}
    }
    var login=controls.find(function(n){return /^(войти|вход|войти в личный кабинет|вход в личный кабинет|войти в аккаунт|войти или зарегистрироваться)$/.test(label(n));});
    if(!login)login=controls.find(function(n){return /^(профиль|личный кабинет)$/.test(label(n));});
    if(!login)return 'waiting';
    window.__esiLoginEntryClicked=true;
    login.click();
    return 'clicked';
})();
