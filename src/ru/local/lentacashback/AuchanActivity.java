package ru.local.lentacashback;

import android.graphics.Color;
import java.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AuchanActivity extends StoreActivity {
    @Override protected String storeName() { return "Ашан"; }
    @Override protected int storeColor() { return Color.rgb(0, 143, 85); }
    @Override protected String storageName() { return "store_auchan_v1"; }
    @Override protected String loginUrl() { return "https://www.auchan.ru/"; }
    @Override protected String historyUrl() { return "https://www.auchan.ru/personal-settings/my-purchases/"; }
    @Override protected String categoriesUrl() { return "https://www.auchan.ru/personal-settings/favorite-categories/"; }
    @Override protected int requiredCategories(int limit) { return limit; }
    @Override protected int receiptSchemaVersion() { return 2; }
    @Override protected int categorySchemaVersion() { return 1; }
    @Override protected boolean requireCompleteHistoryForRecommendations() { return true; }
    @Override protected boolean includeReceipt(JSONObject receipt) {
        try { LocalDate date=LocalDate.parse(receipt.optString("date")); return !date.isBefore(AnalysisWindow.start(LocalDate.now())) && !date.isAfter(LocalDate.now()); }
        catch (Exception invalid) { return false; }
    }
    private String common() { return rawScript("auchan_common"); }
    @Override protected String historyScript() { return common() + rawScript("auchan_history"); }
    @Override protected String detailScript() { return common() + rawScript("auchan_receipt"); }
    @Override protected String categoriesScript() { return common() + rawScript("auchan_categories"); }
    @Override protected String saveSubmissionStateScript() { return "JSON.stringify(window.__esiAuchanSave || {})"; }
    @Override protected String receiptSummaryScript(int index) {
        return common() + "(function(){var all=window.__esiAuchan.activeHistory();var r=all[" + index + "];if(!r)return JSON.stringify({});var copy=Object.assign({},r);delete copy.node;copy.cacheable=all.filter(function(x){return x.url===r.url}).length===1;return JSON.stringify(copy);})()";
    }
    @Override protected String openReceiptScript(int index) {
        return common() + "(function(){var r=window.__esiAuchan.activeHistory()[" + index + "];if(r){window.__esiAuchanExpected=Object.assign({},r);delete window.__esiAuchanExpected.node;r.node.querySelector('p').click();}})()";
    }
    @Override protected String loadMoreScript() { return "(function(){var b=document.querySelector('#showMoreButton');if(b&&!b.disabled)b.click();})()"; }
    @Override protected String applyRecommendationsScript(String namesJson) {
        String read = rawScript("auchan_categories").trim();
        if (read.endsWith(";")) read = read.substring(0, read.length() - 1);
        return common() + rawScript("auchan_apply").replace("__CATEGORIES__", "JSON.parse(" + read + ")").replace("__NAMES__",namesJson);
    }
    @Override protected String categoryNotice(JSONArray available) {
        JSONObject first = available.optJSONObject(0);
        return first == null ? "" : first.optString("terms") + " Выбор действует до конца месяца и меняется один раз в месяц. Возврат начисляется баллами: 1 балл даёт 1 ₽ скидки, вывести его деньгами нельзя. По чекам нельзя проверить все акционные исключения, поэтому расчёт показывает верхнюю оценку.";
    }
    @Override protected boolean allowedHost(String host) { return host.equals("auchan.ru") || host.endsWith(".auchan.ru"); }
}
