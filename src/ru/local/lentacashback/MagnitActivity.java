package ru.local.lentacashback;

import android.graphics.Color;

public final class MagnitActivity extends StoreActivity {
    private static final String HISTORY_JS = "(function(){" +
            "var text=document.body?document.body.innerText:'';" +
            "var cards=Array.from(document.querySelectorAll('.unit-transaction-list-item')).filter(function(e){return e.innerText.indexOf('Покупка')===0});" +
            "return JSON.stringify({ready:text.indexOf('История операций')>=0,count:cards.length,more:false});" +
            "})()";
    @Override protected String storeName() { return "Магнит"; }
    @Override protected int storeColor() { return Color.rgb(218, 31, 38); }
    @Override protected String storageName() { return "store_magnit_v1"; }
    @Override protected String loginUrl() { return "https://magnit.ru/profile"; }
    @Override protected String historyUrl() { return "https://magnit.ru/profile/transactions"; }
    @Override protected String categoriesUrl() { return "https://magnit.ru/profile/favorite-categories"; }
    @Override protected String historyScript() { return HISTORY_JS; }
    @Override protected String detailScript() { return rawScript("magnit_receipt"); }
    @Override protected int receiptSchemaVersion() { return 2; }
    @Override protected int categorySchemaVersion() { return 3; }
    @Override protected String receiptSummaryScript(int index) { return rawScript("magnit_summary").replace("__INDEX__", Integer.toString(index)).replace("__TODAY__", java.time.LocalDate.now().toString()); }
    @Override protected boolean requireCompleteHistoryForRecommendations() { return true; }
    @Override protected String categoriesScript() { return rawScript("magnit_categories").replace("__NEXT_MONTH__", new String[]{"Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"}[java.time.LocalDate.now().plusMonths(1).getMonthValue() - 1]).replace("__CURRENT_MONTH__", java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", new java.util.Locale("ru")))); }
    @Override protected String applyRecommendationsScript(String namesJson) {
        return "(function(names){" +
                "if(window.__esiCategoriesApplied)return JSON.stringify({count:0,already:true});window.__esiCategoriesApplied=true;" +
                "var norm=function(s){return(s||'').toLowerCase().replace(/\\s+/g,' ').trim()};" +
                "var cards=Array.from(document.querySelectorAll('.cashback-card'));var count=0;" +
                "cards.forEach(function(card){var name=norm((card.innerText.split('\\n')[0]||''));var wanted=names.some(function(n){return norm(n)===name});" +
                "var box=card.querySelector('input[type=checkbox]');if(box&&!box.disabled&&box.checked!==wanted){box.click();count++}});" +
                "if(count)setTimeout(function(){var save=Array.from(document.querySelectorAll('button')).find(function(b){return b.innerText.trim().indexOf('Сохранить выбор')===0});if(save)save.click()},700);" +
                "return JSON.stringify({count:count})})(" + namesJson + ")";
    }
    @Override protected String openReceiptScript(int index) {
        return "(function(){var a=Array.from(document.querySelectorAll('.unit-transaction-list-item')).filter(function(e){return e.innerText.indexOf('Покупка')===0});var card=a[" + index + "];if(card){" +
                "var m=card.innerText.match(/([0-9][0-9 \\u00a0\\u202f]*(?:[.,][0-9]{1,2})?)\\s*₽/);var t=card.innerText.match(/[0-9]{2}:[0-9]{2}/);" +
                "window.__esiMagnitTarget={cents:m?Math.round(Number(m[1].replace(/[ \\u00a0\\u202f]/g,'').replace(',','.'))*100):null,time:t?t[0]:''};" +
                "window.__esiMagnitStable=null;card.click()}})()";
    }
    @Override protected String loadMoreScript() { return "void(0)"; }
    @Override protected boolean allowedHost(String host) { return host.equals("magnit.ru") || host.endsWith(".magnit.ru"); }
}
