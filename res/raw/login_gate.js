(function () {
    if (!document.body || document.readyState === 'loading') return JSON.stringify({loginRequired:false});
    function visible(node) {
        if (!node || !node.getBoundingClientRect) return false;
        var rect=node.getBoundingClientRect(), style=getComputedStyle(node);
        return rect.width>0 && rect.height>0 && style.display!=='none' && style.visibility!=='hidden';
    }
    function text(node) { return String(node.innerText || node.textContent || '').replace(/\s+/g,' ').trim().toLowerCase().replace(/ё/g,'е'); }
    var body=text(document.body);
    var fields=Array.from(document.querySelectorAll('input')).filter(visible);
    var authField=fields.some(function(n){
        var type=String(n.type||'').toLowerCase(), hint=[n.name,n.id,n.placeholder,n.autocomplete,n.getAttribute('aria-label')].join(' ').toLowerCase();
        return String(n.inputMode||'').toLowerCase()==='tel' || type==='tel' || type==='password' || /phone|телефон|one-time-code|sms|смс|otp/.test(hint);
    });
    var authWords=/войти|вход|авторизац|код из|код подтверждения|получить код/.test(body);
    var form=authField && authWords;
    var controls=Array.from(document.querySelectorAll('button,a,[role="button"]')).filter(visible);
    var signIn=controls.some(function(n){return /^(войти|вход|войти в личный кабинет|вход в личный кабинет|войти в аккаунт|войти или зарегистрироваться|войти в x5 клуб)$/.test(text(n));});
    var loggedIn=controls.some(function(n){return /^(выйти|выйти из аккаунта|выйти из личного кабинета)$/.test(text(n));});
    var protectedContent=/история операций|история покупок|мои покупки/.test(body) && !/войдите|необходимо войти|нужно войти|требуется авторизация/.test(body);
    var denied=/войдите в (личный кабинет|аккаунт|профиль)|необходимо (войти|авторизоваться)|требуется авторизация|для просмотра.{0,60}(войдите|авторизуйтесь)/.test(body);
    var path=String(location.pathname||'').toLowerCase();
    var authPath=/(^|\/)(login|signin|sign-in|auth|authorization)(\/|$)/.test(path);
    return JSON.stringify({loginRequired:form || denied || (authPath && !loggedIn) || (signIn && !loggedIn && !protectedContent),formVisible:form});
})();
