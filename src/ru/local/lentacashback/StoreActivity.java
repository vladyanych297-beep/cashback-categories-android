package ru.local.lentacashback;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceError;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import java.time.LocalDate;

abstract class StoreActivity extends Activity {
    private enum Phase { IDLE, AUTH, HISTORY, DETAIL, CATEGORIES, VERIFY, CHECK_SAVED }
    private final Handler handler = new Handler();
    private Phase phase = Phase.IDLE;
    private WebView web;
    private ScrollView dashboard;
    private LinearLayout dashboardBody;
    private TextView status;
    private JSONArray receipts = new JSONArray();
    private JSONArray categories = new JSONArray();
    private String categoryMonth = "";
    private int targetIndex = -1;
    private int receiptCount = 0;
    private int attempts = 0;
    private int emptyHistoryPolls;
    private int categoryLimit = 5;
    private String categoriesChecked = "", reviewedSignature = "";
    private java.time.LocalDate reviewedDate;
    private JSONArray confirmedNames;
    private boolean reviewRequested;
    private boolean categoriesReadOnly;
    private boolean evaluating;
    private long evaluationId;
    private int unauthorizedPolls;
    private boolean showingBrowser;
    private String approvedPeriod = "";
    private int detailRetries;
    private int failedReceipts;
    private boolean historyComplete;
    private String historyNotice = "";
    private String observedSiteStart = "";
    private JSONObject pendingSummary;
    private SyncJournal journal;

    private android.content.SharedPreferences prefs() { return SecurePreferences.open(this, storageName()); }

    protected abstract String storeName();
    protected abstract int storeColor();
    protected abstract String storageName();
    protected abstract String loginUrl();
    protected abstract String historyUrl();
    protected abstract String categoriesUrl();
    protected abstract String historyScript();
    protected abstract String detailScript();
    protected abstract String categoriesScript();
    protected abstract String applyRecommendationsScript(String namesJson);
    protected String saveSubmissionStateScript() { return ""; }
    protected abstract String openReceiptScript(int index);
    protected abstract String loadMoreScript();
    protected abstract boolean allowedHost(String host);
    protected void resetHistoryPeriods() {}
    protected boolean advanceHistoryPeriod() { return false; }
    protected String historyPeriodLabel() { return ""; }
    protected LocalDate analysisStartDate() { return AnalysisWindow.start(LocalDate.now()); }
    protected String analysisPeriodLabel() { return "последние 90 дней"; }
    protected boolean includeReceipt(JSONObject receipt) { return true; }
    protected int receiptSchemaVersion() { return 1; }
    protected int categorySchemaVersion() { return 2; }
    protected String receiptSummaryScript(int index) { return "JSON.stringify({})"; }
    protected boolean requireCompleteHistoryForRecommendations() { return false; }
    protected int requiredCategories(int limit) { return 1; }
    protected String categoryNotice(JSONArray available) { return ""; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try {
            receipts = new JSONArray(prefs().getString("receipts", "[]"));
            if (prefs().getInt("receipt_schema", 1) < receiptSchemaVersion()) {
                prefs().edit().putString("receipts_before_parser_upgrade", receipts.toString()).putString("receipts", "[]")
                        .putBoolean("history_complete", false).putInt("receipt_schema", receiptSchemaVersion()).putString("history_site_start", observedSiteStart).apply();
                receipts = new JSONArray();
            }
            historyComplete = prefs().getBoolean("history_complete", false);
            historyNotice = prefs().getString("history_notice", "");
            receipts = deduplicateReceipts(receipts);
            categories = new JSONArray(prefs().getString("categories", "[]"));
            if ("Магнит".equals(storeName())) {
                java.util.LinkedHashMap<String,JSONObject> distinct = new java.util.LinkedHashMap<>();
                for(int i=0;i<categories.length();i++) {
                    JSONObject row=categories.optJSONObject(i);
                    if(row==null) continue;
                    String key=CashbackRules.categoryKey(row.optString("name"));
                    if(!distinct.containsKey(key) || row.optBoolean("selected")) distinct.put(key,row);
                }
                categories=new JSONArray(distinct.values());
            }
            categoryMonth = prefs().getString("month", "");
            categoryLimit = prefs().getInt("category_limit", 5);
            categoriesChecked = prefs().getString("categories_checked", "");
            categoriesReadOnly = prefs().getBoolean("categories_read_only", false);
            if (categoriesReadOnly && "Магнит".equals(storeName()) && categories.length()>0)
                categoryLimit = Math.min(categoryLimit, categories.length());
            if (prefs().getInt("categories_schema", 0) < categorySchemaVersion()) {
                categoriesChecked = "";
                categoryMonth = "";
            }
        } catch (Exception error) { AppUi.storageError(this); return; }
        journal = new SyncJournal(prefs(), "", receiptSchemaVersion());
        journal.recover();
        if(!"never".equals(journal.state()) && !journal.complete())historyComplete=false;
        makeUi();
        renderDashboard();
        refreshCatalog();
    }

    private void refreshCatalog() {
        CatalogReports.offer(this, CatalogProduct.chainForStore(storeName()), receipts, () -> {
            if (!isFinishing() && !isDestroyed() && !showingBrowser && phase == Phase.IDLE) renderDashboard();
        });
    }
    private JSONArray analysisReceipts() {
        try (CatalogDictionary catalog = new CatalogDictionary(this)) {
            return catalog.forAnalysis(CatalogProduct.chainForStore(storeName()), receipts);
        } catch (Exception error) {
            android.util.Log.w("CatalogDictionary", "Identity cache unavailable"); return receipts;
        }
    }
    private void makeUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(247, 249, 252));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        AppUi.compactContent(this, root);
        getWindow().setStatusBarColor(storeColor());
        TextView title = new TextView(this);
        title.setText(storeName());
        title.setTextSize(22);
        title.setTextColor(Color.WHITE);
        title.setPadding(dp(16), dp(14), dp(16), dp(14));
        title.setBackgroundColor(storeColor());
        root.addView(title);

        AppUi.storeActions(this,root,()->navigate(true),()->navigate(false),()->openLoginPage(false),this::startSync);
        status = new TextView(this);
        status.setPadding(dp(16), dp(4), dp(16), dp(8));
        status.setTextColor(Color.rgb(68, 76, 88));
        root.addView(status);

        dashboard = new ScrollView(this);
        dashboardBody = new LinearLayout(this);
        CatalogDictionary.watchDashboard(dashboardBody, CatalogProduct.chainForStore(storeName()), () -> !showingBrowser && phase == Phase.IDLE, this::renderDashboard);
        dashboardBody.setOrientation(LinearLayout.VERTICAL);
        dashboardBody.setPadding(dp(18), dp(8), dp(18), dp(28));
        dashboard.addView(dashboardBody);
        root.addView(dashboard, new LinearLayout.LayoutParams(-1, 0, 1));

        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString(settings.getUserAgentString().replace("; wv", "").replace("Version/4.0 ", ""));
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String host = uri.getHost();
                if ("https".equalsIgnoreCase(uri.getScheme()) && host != null && allowedHost(host)) return false;
                AppUi.openExternal(StoreActivity.this, uri);
                return true;
            }
            @Override public void onPageFinished(WebView view, String url) { scheduleTick(900); }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, android.webkit.WebResourceResponse response) {
                if(phase==Phase.IDLE && !showingBrowser)return;
                if(request.isForMainFrame() && response.getStatusCode()==401){
                    if(phase!=Phase.IDLE){
                        // Some store pages return 401 before their normal session refresh completes.
                        // Let the page hydrate; the login gate and parsers verify the actual result.
                        unauthorizedPolls=1;evaluationId++;evaluating=false;showBrowser();
                        say("Проверяю вход после ответа сайта…");scheduleTick(1200);
                    }
                    return;
                }
                if(request.isForMainFrame() && response.getStatusCode()>=400){
                    stopSync("Сайт магазина ответил HTTP "+response.getStatusCode()+". Повторите загрузку позже. Сохранённые чеки доступны в обзоре.");showDashboard();
                }
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if(phase==Phase.IDLE && !showingBrowser)return;
                if (request.isForMainFrame()) {
                    journal.interrupt("Не удалось загрузить сайт магазина. Проверьте соединение и повторите загрузку.");
                    phase = Phase.IDLE;
                    evaluating = false;
                    handler.removeCallbacks(ticker);
                    say("Не удалось загрузить сайт магазина. Проверьте соединение и нажмите «Обновить». Сохранённые чеки доступны в обзоре.");
                    showDashboard();
                }
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        web.setVisibility(View.GONE);
    }

    private void startSync() {
        evaluationId++;unauthorizedPolls=0;
        journal.attempt();
        reviewRequested = false;
        phase = Phase.AUTH;
        evaluating = false;
        attempts = 0;
        showBrowser();
        say("Проверяю вход в личный кабинет " + storeName() + "…");
        web.loadUrl(categoriesUrl());
        scheduleTick(1000);
    }

    private void beginSync() {
        journal.begin();
        reviewRequested = false;
        historyComplete = false;
        detailRetries = 0;
        failedReceipts = 0;
        historyNotice = "";
        observedSiteStart = "";
        prefs().edit().putString("history_notice", "").apply();
        prefs().edit().putBoolean("history_complete", false).apply();
        resetHistoryPeriods();
        receipts = deduplicateReceipts(receipts);
        prefs().edit().putString("receipts", receipts.toString()).apply();
        phase = Phase.HISTORY;
        targetIndex = -1;
        receiptCount = 0;
        attempts = 0;
        emptyHistoryPolls = 0;
        String period = historyPeriodLabel();
        say("Считываю чеки " + storeName() + (period.isEmpty() ? "" : ": " + period) + "…");
        showBrowser();
        web.loadUrl(historyUrl());
        scheduleTick(1100);
    }

    private void tick() {
        if (phase == Phase.IDLE || evaluating) return;
        if(unauthorizedPolls>0 && ++unauthorizedPolls>12){unauthorizedPolls=0;openLoginPage(false);return;}
        if (phase == Phase.CHECK_SAVED && attempts >= (saveSubmissionStateScript().isEmpty() ? 8 : 24)) { phase = Phase.IDLE; say("Сохранение не подтверждено. Проверьте выбранные категории на сайте магазина; повторного сохранения не выполнялось."); return; }
        if (++attempts > 150) { stopSync("Не удалось прочитать страницу. Повторите загрузку; проверенные чеки сохранены."); showDashboard(); return; }
        String url = web.getUrl();
        try {
            String host = url == null ? null : Uri.parse(url).getHost();
            if (url == null || "about:blank".equals(url)) { scheduleTick(900); return; }
            if (host == null || !allowedHost(host)) { openLoginPage(false); return; }
        } catch (Exception error) { phase = Phase.IDLE; say("Не удалось определить страницу входа."); return; }
        evaluating = true;
        evalJson(rawScript("login_gate"), auth -> {
            if (auth.optBoolean("loginRequired")) { openLoginPage(auth.optBoolean("formVisible")); return; }
            readCurrentPage();
        });
    }

    private void openLoginPage(boolean formAlreadyVisible) {
        boolean checkingSaved = phase == Phase.CHECK_SAVED;
        boolean loginRequired = phase != Phase.IDLE;
        unauthorizedPolls=0;
        if (loginRequired) journal.interrupt("Для продолжения требуется вход в личный кабинет.");
        phase = Phase.IDLE;
        evaluating = false;
        reviewRequested = false;
        confirmedNames = null;
        handler.removeCallbacks(ticker);
        showBrowser();
        say(loginRequired ? (checkingSaved ? "Сохранение не подтверждено. " : "") + "Войдите в личный кабинет " + storeName() + ", затем нажмите «Обновить»."
                : "Открываю сайт "+storeName()+". Для загрузки покупок нажмите «Обновить».");
        if (!formAlreadyVisible) AppUi.openLogin(this, web, handler, loginUrl(), () -> phase == Phase.IDLE);
    }

    private void readCurrentPage() {
        if (phase == Phase.IDLE) return;
        evaluating = true;
        if (phase == Phase.AUTH) evalJson("window.__esiInspectOnly=true;" + categoriesScript(), data -> {
            if (data.optBoolean("ready")){unauthorizedPolls=0;beginSync();}
            else scheduleTick(900);
        });
        else if (phase == Phase.HISTORY) evalJson(historyScript(), this::processHistory);
        else if (phase == Phase.DETAIL) evalJson(detailScript(), this::processDetail);
        else if (phase == Phase.CATEGORIES) evalJson(categoriesScript(), this::processCategories);
        else if (phase == Phase.VERIFY) evalJson(categoriesScript(), this::verifyConfirmedCategories);
        else if (phase == Phase.CHECK_SAVED) evalJson("window.__esiInspectOnly=true;" + categoriesScript(), this::checkSavedCategories);
    }

    private void processHistory(JSONObject data) {
        if (!data.optString("unavailablePeriod").isEmpty()) {
            observedSiteStart = data.optString("availableFromDate");
            historyNotice = "Сайт не предоставляет историю за " + data.optString("unavailablePeriod")
                    + ". Доступные месяцы начинаются с " + data.optString("availableFrom")
                    + ". Расчёт использует только загруженные покупки.";
            prefs().edit().putString("history_notice", historyNotice).apply();
            finishHistoryPeriod(); return;
        }
        if (data.optBoolean("preparing")) {
            String period = historyPeriodLabel();
            say("Подготавливаю историю " + storeName() + (period.isEmpty() ? "" : ": " + period) + "…");
            scheduleTick(1200);
            return;
        }
        if (!data.optBoolean("ready")) { scheduleTick(900); return; }
        unauthorizedPolls=0;
        int count = data.optInt("count");
        if (data.optBoolean("more")) {
            say("Загружаю историю: найдено чеков " + count + "…");
            web.evaluateJavascript(loadMoreScript(), null);
            scheduleTick(1300);
            return;
        }
        if (targetIndex < 0) {
            if (count == 0) {
                if (++emptyHistoryPolls < 5) { scheduleTick(900); return; }
                finishHistoryPeriod(); return;
            }
            receiptCount = count;
            journal.found(count);
            targetIndex = 0;
            attempts = 0;
        }
        if (targetIndex >= receiptCount) { finishHistoryPeriod(); return; }
        // A reopened list can expose only its first batch while the remaining cards hydrate.
        if (count <= targetIndex) { scheduleTick(900); return; }
        phase = Phase.DETAIL;
        String period = historyPeriodLabel();
        say((period.isEmpty() ? "" : period + ": ") + "чек " + (targetIndex + 1) + " из " + receiptCount + "…");
        if (receiptSchemaVersion() > 1) {
            evaluating = true;
            evalJson(receiptSummaryScript(targetIndex), summary -> {
                pendingSummary = summary;
                if(journal.reusable(summary,receipts)){journal.reused();advanceReceipt(false);return;}
                web.evaluateJavascript(openReceiptScript(targetIndex), null); scheduleTick(1000);
            });
        } else { web.evaluateJavascript(openReceiptScript(targetIndex), null); scheduleTick(1000); }
    }

    private void processDetail(JSONObject data) {
        if (!data.optBoolean("ready")) {
            if (requireCompleteHistoryForRecommendations() && (data.optBoolean("unavailable") || attempts >= 18)) {
                boolean summaryOnly = pendingSummary != null && pendingSummary.optBoolean("detailUnavailable");
                if (++detailRetries <= (summaryOnly ? 3 : 2)) {
                    attempts = 0; say("Повторяю загрузку чека " + (targetIndex + 1) + " из " + receiptCount + "…");
                    phase = Phase.HISTORY;
                    web.loadUrl(historyUrl()); scheduleTick(summaryOnly ? 2000L * detailRetries : 3000L); return;
                }
                if (summaryOnly && (data.optBoolean("unavailable") || data.optBoolean("emptyDetail"))) {
                    try { LocalDate.parse(pendingSummary.getString("date")); }
                    catch (Exception invalid) { pendingSummary = null; }
                    if (pendingSummary != null && pendingSummary.optDouble("paid", -1) >= 0) { processDetail(pendingSummaryWithReady()); return; }
                }
                failedReceipts++;
                journal.failed();
                prefs().edit().putInt("history_failed", failedReceipts).apply();
                say("Чек " + (targetIndex + 1) + " недоступен. Продолжаю проверять остальные; история будет отмечена неполной.");
                advanceReceipt(); return;
            }
            scheduleTick(850); return;
        }
        String id = receiptKey(data);
        boolean exists = false;
        JSONArray refreshed = new JSONArray();
        for (int i = 0; i < receipts.length(); i++) {
            JSONObject receipt = receipts.optJSONObject(i);
            if (receipt != null && pendingSummary != null && !id.equals(pendingSummary.optString("url")) && pendingSummary.optString("url").equals(receiptKey(receipt))) continue;
            if (receipt != null && id.equals(receiptKey(receipt))) { refreshed.put(data); exists = true; }
            else if (receipt != null) refreshed.put(receipt);
        }
        if (!exists && includeReceipt(data)) refreshed.put(data);
        receipts = refreshed;
        journal.read(pendingSummary,data);
        prefs().edit().putString("receipts", receipts.toString()).apply();
        advanceReceipt();
    }

    private JSONObject pendingSummaryWithReady() {
        try { pendingSummary.put("ready", true); } catch (Exception error) { throw new IllegalStateException(error); }
        return pendingSummary;
    }

    private void advanceReceipt() { advanceReceipt(true); }
    private void advanceReceipt(boolean reload) {
        targetIndex++;
        detailRetries = 0;
        attempts = 0;
        phase = Phase.HISTORY;
        if (targetIndex >= receiptCount) finishHistoryPeriod();
        else if(reload) { web.loadUrl(historyUrl()); scheduleTick(1800); }
        else scheduleTick(60);
    }

    private void finishHistoryPeriod() {
        if (advanceHistoryPeriod()) {
            phase = Phase.HISTORY;
            targetIndex = -1;
            receiptCount = 0;
            attempts = 0;
            emptyHistoryPolls = 0;
            say("Загружаю " + historyPeriodLabel() + "…");
            web.loadUrl(historyUrl());
            scheduleTick(1100);
        } else {
            historyComplete = failedReceipts == 0 && historyNotice.isEmpty();
            if(historyComplete) receipts=journal.reconcile(receipts,"receipts");
            journal.finish(historyComplete);
            prefs().edit().putBoolean("history_complete", historyComplete).putInt("history_failed", failedReceipts)
                    .putInt("receipt_schema", receiptSchemaVersion()).apply();
            openCategories();
        }
    }

    private void openCategories() {
        phase = Phase.CATEGORIES;
        attempts = 0;
        say("Считываю категории " + storeName() + "…");
        web.loadUrl(categoriesUrl());
        scheduleTick(1000);
    }

    private void processCategories(JSONObject data) {
        if (!data.optBoolean("ready")) { scheduleTick(900); return; }
        unauthorizedPolls=0;
        categories = data.optJSONArray("items");
        if (categories == null) categories = new JSONArray();
        categoryMonth = data.optString("month");
        categoriesReadOnly = data.optBoolean("readOnly");
        categoryLimit = Math.max(1, Math.min(12, data.optInt("limit", 5)));
        categoriesChecked = LocalDate.now().toString();
        journal.categoriesChecked();
        prefs().edit().putBoolean("categories_read_only", categoriesReadOnly).putInt("categories_schema", categorySchemaVersion())
                .putString("categories", categories.toString()).putString("month", categoryMonth).putInt("category_limit", categoryLimit).putString("categories_checked", categoriesChecked).apply();
        refreshCatalog();
        phase = Phase.IDLE;
        say("Готово: " + receipts.length() + " чеков, " + categories.length() + " категорий. "
                + (!historyComplete && requireCompleteHistoryForRecommendations() ? "История неполна: недоступных чеков — " + failedReceipts + "." : categoriesReadOnly ? "Действующие категории обновлены. Новый выбор пока недоступен." : "Выбор требует вашего подтверждения."));
        showDashboard();
        if (reviewRequested) { reviewRequested = false; reviewCategories(); }
    }

    private boolean categoriesFresh() { return CashbackPeriod.fresh(categoriesChecked, categoryMonth, LocalDate.now()); }
    private void reviewCategories() {
        if (requireCompleteHistoryForRecommendations() && (!historyComplete || (!"never".equals(journal.state()) && !journal.complete()))) {
            say("Сначала завершите загрузку истории. По неполным чекам рекомендации и сохранение выбора недоступны."); return;
        }
        if (categoriesReadOnly) { say("Магазин показывает уже выбранные категории. Новый выбор пока недоступен; действующие ставки обновлены."); return; }
        if (!categoriesFresh()) { say("Период категорий не определён или устарел. Проверьте доступный период на сайте магазина."); showBrowser(); return; }
        reviewedDate = LocalDate.now();
        reviewedSignature = CategoryConfirmation.signature(categories, categoryMonth, categoryLimit, reviewedDate);
        CategoryConfirmation.show(this, storeName(), categoryMonth,
                RecommendationEngine.rankBetween(analysisReceipts(), categories, analysisStartDate(), LocalDate.now(), categoryLimit), categoryLimit, requiredCategories(categoryLimit), names -> {
            confirmedNames = names;
            phase = Phase.VERIFY; attempts = 0;
            say("Проверяю период и условия перед сохранением выбора…");
            showBrowser(); scheduleTick(100);
        });
    }
    private void verifyConfirmedCategories(JSONObject data) {
        if (!data.optBoolean("ready")) { scheduleTick(900); return; }
        if (data.optBoolean("readOnly")) { reviewRequested = true; processCategories(data); return; }
        JSONArray current = data.optJSONArray("items");
        if (current == null || !reviewedDate.equals(LocalDate.now()) ||
                !reviewedSignature.equals(CategoryConfirmation.signature(current, data.optString("month"), Math.max(1, Math.min(12, data.optInt("limit", 5))), LocalDate.now()))) {
            reviewRequested = true;
            say("Категории или период изменились. Проверьте новый расчёт.");
            processCategories(data); return;
        }
        approvedPeriod = CashbackPeriod.key(data.optString("month"), LocalDate.now());
        phase = Phase.IDLE;
        evaluating = true;
        evalJson(applyRecommendationsScript(confirmedNames.toString()), this::processAppliedRecommendations);
    }

    private void processAppliedRecommendations(JSONObject data) {
        if (!data.optString("error").isEmpty()) {
            phase = Phase.IDLE;
            say("Выбор не отправлен: " + data.optString("error"));
            return;
        }
        phase = Phase.CHECK_SAVED; attempts = 0;
        if (!saveSubmissionStateScript().isEmpty()) {
            say("Проверяю отправку и сохранение выбора…");
            scheduleTick(900);
            return;
        }
        say("Выбор отправлен. Проверяю сохранённые категории после перезагрузки страницы…");
        handler.postDelayed(() -> { if (phase == Phase.CHECK_SAVED) { web.reload(); scheduleTick(1800); } }, 2200);
    }

    private void checkSavedCategories(JSONObject data) {
        if (data.optBoolean("ready") && CategoryConfirmation.saved(data, confirmedNames, approvedPeriod)) {
            reviewRequested = false; processCategories(data);
            say("Сохранение подтверждено: сайт показывает выбранные категории за " + approvedPeriod + ".");
        } else if (!saveSubmissionStateScript().isEmpty() && attempts >= 5) {
            evaluating = true;
            evalJson(saveSubmissionStateScript(), status -> {
                if ("not-sent".equals(status.optString("state"))) {
                    phase = Phase.IDLE;
                    say("Выбор не отправлен: сайт магазина не подготовил подтверждённые категории к сохранению.");
                } else {
                    if ("submitted".equals(status.optString("state"))) web.loadUrl(categoriesUrl());
                    scheduleTick(1400);
                }
            });
        } else scheduleTick(1200);
    }

    private interface Result { void accept(JSONObject data); }
    private void evalJson(String script, Result result) {
        final Phase requested = phase;
        final long requestId=++evaluationId;
        handler.postDelayed(()->{
            if(requestId==evaluationId && evaluating && phase==requested && phase!=Phase.IDLE){
                evaluationId++;evaluating=false;scheduleTick(900);
            }
        },12000);
        web.evaluateJavascript(script, value -> {
            if(requestId!=evaluationId)return;
            evaluating = false;
            if (phase != requested || isFinishing() || isDestroyed()) return;
            try {
                Object inner = new JSONTokener(value).nextValue();
                result.accept(new JSONObject((String) inner));
            } catch (Exception error) { scheduleTick(900); }
        });
    }

    private void renderDashboard() {
        if (dashboardBody == null) return;
        dashboardBody.removeAllViews();
        addText((categoriesReadOnly ? "Действующие категории — " : "Рекомендованные категории — ") + storeName(), 23, true);
        addText("История этого магазина хранится на телефоне отдельно от других сетей. Отправка названий для справочника управляется в разделе «Данные и конфиденциальность».", 14, false);
        int withoutDetails = 0;
        for (int i=0;i<receipts.length();i++) if (receipts.optJSONObject(i) != null && receipts.optJSONObject(i).optBoolean("detailUnavailable")) withoutDetails++;
        addText((withoutDetails > 0 ? "Сохранено операций: " : "Сохранено чеков: ") + receipts.length() + ". Категорий: " + categories.length() + ".", 15, false);
        if (!historyNotice.isEmpty()) addText(historyNotice, 15, false);
        if (!categoryMonth.isEmpty()) addText(categoryMonth, 16, true);
        ImportStatusView.append(this,dashboardBody,journal,receipts,categoriesChecked,this::startSync);
        String notice = categoryNotice(categories);
        if (!notice.isEmpty()) addText(notice, 14, false);
        if (withoutDetails > 0) addText("Операций без товарной детализации на сайте магазина: " + withoutDetails + ". Их суммы показаны отдельно; рекомендации учитывают только известные товары.", 15, true);
        boolean historyReady = !requireCompleteHistoryForRecommendations() || (historyComplete && ("never".equals(journal.state()) || journal.complete()));
        if (!historyReady) addText("История загружена не полностью. Сумма относится только к проверенным сохранённым чекам. Обновите историю; рекомендации появятся после полной загрузки.", 15, true);
        boolean fresh = categoriesFresh();
        if (!fresh) addText("Категории требуют обновления для текущего месяца. Старые ставки не используются для рекомендаций.", 15, true);
        JSONArray analyzed = analysisReceipts();
        List<RecommendationEngine.Recommendation> ranked = RecommendationEngine.rankBetween(analyzed, fresh && historyReady ? categories : new JSONArray(), analysisStartDate(), LocalDate.now(), categoryLimit);
        int shown = 0;
        double totalBenefit=0;boolean upperBound=false;
        for (RecommendationEngine.Recommendation r : ranked) {
            if (!r.recommended) continue;
            if (shown >= categoryLimit) break;
            shown++;
            totalBenefit+=r.contribution;upperBound|=r.upperBound;
            addText(shown + ". " + r.name + " — " + money(r.spend) + " ₽ за " + analysisPeriodLabel(), 17, true);
            addText("Ставка " + format(r.rate) + "% · вклад в набор " + (r.upperBound?"до ":"≈ ") + money(r.contribution) + " ₽ · позиций: " + r.items, 13, false);
            RecommendationDetails.add(this,dashboardBody,r,ranked,analyzed,categories,categoryLimit);
        }
        if(shown>0) {
            addText("Расчётная выгода набора на покупках за " + analysisPeriodLabel() + ": " + (upperBound?"до ":"≈ ") + money(totalBenefit) + " ₽. Один товар учитывается один раз.",16,true);
            if(upperBound)addText("Для товаров без сведений об акционных исключениях показана верхняя оценка; фактическая выгода может быть ниже.",14,false);
        }
        if (shown > 0 && shown < categoryLimit && !categoriesReadOnly) addText("По истории найдено выгодных категорий: " + shown + " из " + categoryLimit + " доступных мест. Остальные категории сравните с планируемыми покупками: история не позволяет обосновать их выбор.", 15, true);
        if (shown == 0) addText(!fresh ? "Обновите категории магазина для расчёта рекомендаций." : !historyReady ? "Рекомендации появятся после полной загрузки истории."
                : receipts.length() == 0 ? "Пока нет данных для рекомендации. Войдите и обновите историю."
                : "В сохранённых чеках не найдены покупки для доступных категорий кэшбэка.", 16, false);
        addText("Оценка строится по названиям товаров; точные правила начисления определяет торговая сеть.", 13, false);
        Button apply = new Button(this);
        apply.setText(categoriesReadOnly ? "Проверить доступность выбора" : "Установить категории кэшбэка");
        apply.setAllCaps(false);
        apply.setOnClickListener(v -> {
            reviewRequested = true;
            phase = Phase.CATEGORIES;
            attempts = 0;
            say("Проверяю доступные категории " + storeName() + "…");
            showBrowser();
            web.loadUrl(categoriesUrl());
            scheduleTick(1000);
        });
        apply.setMinHeight(dp(54));
        dashboardBody.addView(apply, new LinearLayout.LayoutParams(-1, -2));
        Button refresh = new Button(this); refresh.setText("Обновить категории кэшбэка из магазина"); refresh.setAllCaps(false);
        refresh.setOnClickListener(v -> { reviewRequested = false; showBrowser(); openCategories(); });
        refresh.setMinHeight(dp(54));
        dashboardBody.addView(refresh, new LinearLayout.LayoutParams(-1, -2));
        PurchaseStatisticsView.addEntry(this, dashboardBody, storeName(), receipts, fresh ? categories : new JSONArray(),
                prefs(), analysisStartDate(), LocalDate.now(), PurchaseStatisticsView.siteStart(prefs()), historyNotice);
        addText("© 2026 ESI.Company", 12, false);
    }

    private void showBrowser() { showingBrowser = true; dashboard.setVisibility(View.GONE); web.setVisibility(View.VISIBLE); }
    protected String rawScript(String name) {
        int id = getResources().getIdentifier(name, "raw", getPackageName());
        try (java.io.InputStream stream = getResources().openRawResource(id);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] bytes = new byte[4096]; int read;
            while ((read = stream.read(bytes)) >= 0) out.write(bytes, 0, read);
            return new String(out.toByteArray(), "UTF-8");
        } catch (Exception error) { return "JSON.stringify({ready:false})"; }
    }
    private void showDashboard() { showingBrowser = false; web.setVisibility(View.GONE); dashboard.setVisibility(View.VISIBLE); renderDashboard(); }
    private void say(String text) { status.setText(text); }
    private void scheduleTick(long delay) { handler.removeCallbacks(ticker); if (phase != Phase.IDLE) handler.postDelayed(ticker, delay); }
    private final Runnable ticker = this::tick;
    private void addButton(LinearLayout row, String label, View.OnClickListener action) {
        Button button = new Button(this); button.setText(label); button.setTextSize(11); button.setAllCaps(false); button.setOnClickListener(action);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1); p.setMargins(dp(1), 0, dp(1), 0); row.addView(button, p);
    }
    private void addText(String text, int size, boolean strong) {
        TextView view = new TextView(this); view.setText(text); view.setTextSize(size); view.setTextColor(strong ? Color.rgb(15, 44, 88) : Color.rgb(54, 65, 82));
        view.setPadding(0, dp(strong ? 10 : 4), 0, dp(4)); dashboardBody.addView(view, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
    private String format(double value) { return String.format(new Locale("ru", "RU"), "%,.0f", value); }
    private String money(double value) { return String.format(new Locale("ru", "RU"), "%,.2f", value); }

    private JSONArray deduplicateReceipts(JSONArray source) {
        JSONArray unique = new JSONArray();
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < source.length(); i++) {
            JSONObject receipt = source.optJSONObject(i);
            if (receipt == null || !includeReceipt(receipt)) continue;
            String key = receiptKey(receipt);
            if (keys.add(key)) unique.put(receipt);
        }
        return unique;
    }

    private String receiptKey(JSONObject receipt) {
        String value = receipt.optString("url");
        if (value.startsWith("pyaterochka:")) return value;
        try {
            String id = Uri.parse(value).getQueryParameter("popup_id");
            if (id != null && !id.isEmpty()) return "pyaterochka:" + id;
        } catch (Exception ignored) {}
        return value;
    }

    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }

    private void stopSync(String message) {
        journal.interrupt(message);unauthorizedPolls=0;evaluationId++;phase=Phase.IDLE;evaluating=false;reviewRequested=false;confirmedNames=null;
        handler.removeCallbacks(ticker);say(message);
    }
    private void navigate(boolean leave) {
        AppUi.navigateStore(this,phase.name(),leave,()->stopSync("Обновление остановлено. Проверенные чеки сохранены."),this::showDashboard);
    }
    @Override public void onBackPressed() { navigate(true); }
    @Override protected void onDestroy() {
        if(journal!=null && journal.running())journal.interrupt("Обновление прервано. Проверенные чеки сохранены.");
        handler.removeCallbacks(ticker);if(web!=null)web.destroy();super.onDestroy();
    }
    @Override protected void onResume() { super.onResume(); if (dashboardBody != null && !showingBrowser) renderDashboard(); }
}
