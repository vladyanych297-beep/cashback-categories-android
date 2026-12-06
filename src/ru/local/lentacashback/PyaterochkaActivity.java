package ru.local.lentacashback;

import android.graphics.Color;
import java.time.LocalDate;

public class PyaterochkaActivity extends StoreActivity {
    protected String receiptPrefix() { return "Покупка в Пятёрочке"; }
    protected String categoryTitle() { return "Категории Пятёрочки"; }
    protected String receiptNamespace() { return "pyaterochka"; }
    private String storeScripts(String script) {
        return script.replace("Покупка в Пятёрочке", receiptPrefix())
                .replace("Категории Пятёрочки", categoryTitle())
                .replace("==='Пятёрочка'", "==='" + storeName() + "'")
                .replace("'pyaterochka:", "'" + receiptNamespace() + ":");
    }
    private String withCategoryStore(String script, boolean selectTab) {
        return "(function(){var tabs=Array.from(document.querySelectorAll('button')).filter(function(b){return /(?:^|\\s)_chip_/.test(b.className)&&/^(Пятёрочка|Перекрёсток)$/.test(b.innerText.trim());});"
                + "var tab=tabs.find(function(b){return b.innerText.trim()==='" + storeName() + "';});"
                + "if(!tab)return JSON.stringify({ready:false});"
                + "if(!/(?:^|\\s)_selected_/.test(tab.className)){"
                + (selectTab ? "tab.click();" : "")
                + "return JSON.stringify({ready:false});}return " + script + ";})()";
    }
    private int historyPeriod;
    private PyaterochkaHistoryWindow historyWindow = new PyaterochkaHistoryWindow(LocalDate.now());
    @Override protected String storeName() { return "Пятёрочка"; }
    @Override protected int storeColor() { return Color.rgb(22, 145, 72); }
    @Override protected String storageName() { return "store_pyaterochka_v1"; }
    @Override protected int requiredCategories(int limit) { return limit; }
    @Override protected String loginUrl() { return "https://x5club.ru/lk"; }
    @Override protected String historyUrl() {
        return "https://x5club.ru/lk/history";
    }
    @Override protected void resetHistoryPeriods() {
        historyPeriod = 0;
        historyWindow = new PyaterochkaHistoryWindow(LocalDate.now());
    }
    @Override protected LocalDate analysisStartDate() { return new PyaterochkaHistoryWindow(LocalDate.now()).start; }
    @Override protected String analysisPeriodLabel() { return "последние 90 дней"; }
    @Override protected boolean includeReceipt(org.json.JSONObject receipt) {
        return historyWindow.contains(receipt.optString("date"));
    }
    @Override protected boolean advanceHistoryPeriod() {
        historyPeriod++;
        return historyPeriod < historyWindow.monthCount;
    }
    @Override protected String historyPeriodLabel() {
        String[] names = {"январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"};
        LocalDate target = historyWindow.month(historyPeriod);
        return names[target.getMonthValue() - 1] + " — месяц " + (historyPeriod + 1) + " из " + historyWindow.monthCount + " (90 дней)";
    }
    @Override protected String categoriesUrl() { return "https://x5club.ru/lk/loyalty/selectionFavoriteCategories?type=S"; }
    @Override protected String historyScript() {
        String[] full = {"январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"};
        String[] shortNames = {"Янв", "Фев", "Мар", "Апр", "Май", "Июн", "Июл", "Авг", "Сент", "Окт", "Ноя", "Дек"};
        LocalDate target = historyWindow.month(historyPeriod);
        String targetFull = full[target.getMonthValue() - 1] + " " + target.getYear();
        String targetShort = shortNames[target.getMonthValue() - 1];
        return storeScripts(rawScript("pyaterochka_history")).replace("__TARGET_FULL__",targetFull).replace("__TARGET_SHORT__",targetShort);
    }
    @Override protected String detailScript() {
        return storeScripts(rawScript("pyaterochka_receipt")).replace("__HISTORY_YEAR__",String.valueOf(historyWindow.month(historyPeriod).getYear()));
    }
    @Override protected int receiptSchemaVersion() { return 2; }
    @Override protected String receiptSummaryScript(int index) {
        return storeScripts(rawScript("pyaterochka_summary")).replace("__INDEX__",String.valueOf(index))
                .replace("__PERIOD__",historyWindow.month(historyPeriod).toString());
    }
    @Override protected int categorySchemaVersion() { return 3; }
    @Override protected String categoriesScript() {
        String[] names = {"Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"};
        return withCategoryStore(storeScripts(rawScript("pyaterochka_categories")).trim().replace("__NEXT_MONTH__", names[LocalDate.now().plusMonths(1).getMonthValue() - 1])
                .replace("__CURRENT_MONTH__", names[LocalDate.now().getMonthValue() - 1]), true);
    }
    @Override protected String applyRecommendationsScript(String namesJson) {
        return withCategoryStore(rawScript("pyaterochka_apply").trim().replace("__NAMES__", namesJson), false);
    }
    @Override protected String openReceiptScript(int index) {
        return "(function(){var a=Array.from(document.querySelectorAll('button')).filter(function(b){return b.innerText.trim().indexOf('" + receiptPrefix() + "')===0});if(a[" + index + "])a[" + index + "].click()})()";
    }
    @Override protected String loadMoreScript() {
        return "(function(){var b=Array.from(document.querySelectorAll('button')).find(function(x){return x.innerText.trim()==='Показать ещё'});if(b)b.click()})()";
    }
    @Override protected boolean allowedHost(String host) {
        return host.equals("5ka.ru") || host.endsWith(".5ka.ru") || host.equals("x5club.ru") || host.endsWith(".x5club.ru") || host.equals("x5.ru") || host.endsWith(".x5.ru") || host.equals("x5id.ru") || host.endsWith(".x5id.ru");
    }
}
