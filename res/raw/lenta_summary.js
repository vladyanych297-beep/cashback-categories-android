(function(){
    function visible(n){var r=n.getBoundingClientRect();return r.width>0&&r.height>0;}
    function norm(s){return String(s||'').replace(/\s+/g,' ').trim();}
    var cards=Array.from(document.querySelectorAll('.purchases-item')).filter(visible);
    var links=Array.from(document.querySelectorAll('a[href*="/order/shop/"]')).filter(visible).filter(function(n,i,a){return a.findIndex(function(x){return x.href===n.href;})===i;});
    var list=cards.length?cards:links,n=list[__INDEX__];if(!n)return JSON.stringify({});
    var link=cards.length?n.querySelector('a[href*="/order/shop/"]'):n;
    var url=link?link.href.replace('/my-account-mobile/','/my-account/'):'',text=norm(n.innerText||n.textContent);
    // A route is a stronger identity than a display index; ambiguous legacy cards are always reread.
    var key=url||text,unique=list.filter(function(x){return norm(x.innerText||x.textContent)===text;}).length===1;
    return JSON.stringify({url:'lenta-list:'+key,actualUrl:url,fingerprint:text,
        cacheable:!!url || (unique&&/\d{2}:\d{2}/.test(text)&&/₽/.test(text)&&text.length>20)});
})()
