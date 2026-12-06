(function(){
    function norm(n){return String(n.innerText||'').replace(/\s+/g,' ').trim();}
    var cards=Array.from(document.querySelectorAll('button')).filter(function(n){return norm(n).indexOf('Покупка в Пятёрочке')===0;});
    var card=cards[__INDEX__];if(!card)return JSON.stringify({});var text=norm(card);
    var unique=cards.filter(function(n){return norm(n)===text;}).length===1;
    return JSON.stringify({url:'pyaterochka-list:__PERIOD__:'+text,fingerprint:text,
        cacheable:unique&&text.length>30&&/\d/.test(text)&&/₽/.test(text)});
})()
