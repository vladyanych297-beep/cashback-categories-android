package ru.local.lentacashback;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.List;
import java.util.Locale;

public final class LentaActivity extends Activity {
    private static final String HISTORY = "https://lenta.com/my-account/order/";
    private static final String CATEGORIES = "https://lenta.com/my-account/loyalty-select/";
    private static final String LOYALTY = "https://lenta.com/my-account-mobile/loyalty/";
    private static final String PREFS = "local_history_v1";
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
    private String categoriesChecked = "", reviewedSignature = "";
    private java.time.LocalDate reviewedDate;
    private JSONArray confirmedNames;
    private boolean reviewRequested;
    private int targetIndex = -1;
    private int receiptCount = 0;
    private int attempts = 0;
    private int emptyHistoryPolls = 0;
    private String historyDiagnostic = "";
    private boolean evaluating = false;
    private long evaluationId;
    private boolean saveVerificationReloaded;
    private int unauthorizedPolls;
    private int sessionRechecks;
    private int loginSignals;

    private void verifyLogin(boolean signedOut) {
        if (phase != Phase.AUTH) { openLoginPage(false); return; }
        // A redirect or a guest header can precede the account page. Never reload an OTP form.
        if (++loginSignals < 4) { scheduleTick(900); return; }
        if (sessionRechecks >= 1) {
            if (signedOut) openLoginPage(false);
            else { stopSync("Страница Ленты не загрузилась. Повторите обновление."); showDashboard(); }
            return;
        }
        sessionRechecks++; attempts = 0;
        loginSignals = unauthorizedPolls = 0;
        say("Повторно проверяю доступ к категориям Ленты…");
        web.loadUrl(CATEGORIES);
        scheduleTick(1600);
    }
    private boolean showingBrowser = false;
    private java.time.LocalDate dashboardDate;
    private boolean categoriesReadOnly;
    private SyncJournal journal;
    private JSONObject pendingSummary;
    private int detailRetries, failedReceipts;
    private boolean historyComplete;
    private String approvedPeriod = "";

    private static final String HISTORY_JS = "(function(){" +
            "var visible=function(e){if(!e.getBoundingClientRect)return true;var r=e.getBoundingClientRect();return r.width>0&&r.height>0};" +
            "var body=document.body?document.body.innerText:'';" +
            "if(body.includes('Произошла техническая ошибка при запуске')&&body.includes('Попробуйте обновить страницу'))return JSON.stringify({technicalError:true});" +
            "var tab=Array.from(document.querySelectorAll('[role=tab]')).find(function(e){return visible(e)&&['Магазины','Магазин'].indexOf(e.textContent.trim())>=0});" +
            "if(!tab)tab=Array.from(document.querySelectorAll('button.segment,[role=tablist] button,[role=tablist] a,[role=tablist] span')).find(function(e){return ['Магазины','Магазин'].indexOf(e.textContent.trim())>=0 && e.children.length===0});" +
            "var shop=tab&&(tab.closest('[role=tab],button,a')||tab);" +
            "var active=!!shop&&(shop.getAttribute('aria-selected')==='true'||shop.getAttribute('aria-current')==='page'||" +
            "shop.getAttribute('data-state')==='active'||/(^|[^a-z])(active|selected)($|[^a-z])/i.test(shop.className||''));" +
            "if(shop&&!window.__lentaCashbackShopClicked){window.__lentaCashbackShopClicked=true;if(!active){shop.click();" +
            "return JSON.stringify({ready:false,switching:true,shopFound:true,count:0,more:false,empty:false})}};" +
            "var cards=Array.from(document.querySelectorAll('.purchases-item')).filter(visible);" +
            "var links=Array.from(document.querySelectorAll('a[href*=\"/order/shop/\"]')).filter(visible).filter(function(e,i,a){return a.findIndex(function(x){return x.href===e.href})===i});" +
            "var source=cards.length?'cards':links.length?'links':'none';" +
            "var count=source==='cards'?cards.length:links.length;" +
            "if(!count&&shop&&window.__lentaCashbackShopClicked&&!window.__lentaCashbackHistoryScrolled){" +
            "window.__lentaCashbackHistoryScrolled=true;window.scrollTo(0,document.body.scrollHeight);" +
            "return JSON.stringify({ready:false,scrolling:true,shopFound:true,count:0})};" +
            "var more=Array.from(document.querySelectorAll('button')).some(function(b){return visible(b)&&b.textContent.trim()==='Показать ещё'});" +
            "return JSON.stringify({ready:body.indexOf('История покупок')>=0,count:count,source:source,more:more," +
            "shopFound:!!shop,shopClicked:!!window.__lentaCashbackShopClicked," +
            "shopActive:active||!!shop&&(shop.getAttribute('aria-selected')!=='false')," +
            "limit:body.indexOf('Храним историю только за последние три месяца')>=0,empty:body.indexOf('Пока нет покупок')>=0});" +
            "})()";
    private static final String DETAIL_JS = "(function(){" +
            "var nodes=Array.from(document.querySelectorAll('.omni-profile-order-item__body'));" +
            "var text=document.body.innerText;" +
            "var parse=function(s){return Number((s||'').replace(/[^0-9,.-]/g,'').replace(',','.'))||0};" +
            "var get=function(label){var m=text.match(new RegExp(label+'\\\\n([^\\\\n]+)'));return m?parse(m[1]):0};" +
            "var items=nodes.map(function(n){var a=n.innerText.split('\\n').map(function(s){return s.trim()}).filter(Boolean);" +
            "var last=a[a.length-1]||'';return {name:a[0]||'',paid:parse(last.split('·')[0])}}).filter(function(x){return x.name});" +
            "return JSON.stringify({ready:items.length>0 && text.indexOf('Экономия с Лентой')>=0," +
            "url:location.href.replace('/my-account-mobile/','/my-account/'),date:(location.href.match(/20[0-9]{2}-[0-9]{2}-[0-9]{2}/)||[])[0]||''," +
            "items:items,paid:items.reduce(function(a,x){return a+x.paid},0),base:get('Товары без карты Лента'),saving:get('Экономия с Лентой')});" +
            "})()";
    private String categoriesScript() { return AppUi.raw(this, "lenta_categories"); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try {
            receipts = new JSONArray(prefs().getString(PREFS + "_receipts", "[]"));
            categories = new JSONArray(prefs().getString(PREFS + "_categories", "[]"));
            categoryMonth = prefs().getString(PREFS + "_month", "");
            categoriesChecked = prefs().getString(PREFS + "_checked", "");
            categoriesReadOnly = prefs().getBoolean(PREFS + "_read_only", false);
        } catch (Exception error) { AppUi.storageError(this); return; }
        journal=new SyncJournal(prefs(),"lenta_",1);
        journal.recover();historyComplete=journal.complete();
        makeUi();
        renderDashboard();
        CatalogReports.offer(this, "lenta", receipts);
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
        getWindow().setStatusBarColor(Color.rgb(0, 78, 170));

        TextView title = new TextView(this);
        title.setText("Категории Ленты");
        title.setTextSize(22);
        title.setTextColor(Color.WHITE);
        title.setPadding(dp(16), dp(14), dp(16), dp(14));
        title.setBackgroundColor(Color.rgb(0, 78, 170));
        root.addView(title);

        AppUi.storeActions(this,root,()->navigate(true),()->navigate(false),()->openLoginPage(false),this::startSync);

        status = new TextView(this);
        status.setPadding(dp(16), dp(4), dp(16), dp(8));
        status.setTextColor(Color.rgb(68, 76, 88));
        root.addView(status);

        dashboard = new ScrollView(this);
        dashboardBody = new LinearLayout(this);
        CatalogDictionary.watchDashboard(dashboardBody, "lenta", () -> !showingBrowser && phase == Phase.IDLE, this::renderDashboard);
        dashboardBody.setOrientation(LinearLayout.VERTICAL);
        dashboardBody.setPadding(dp(18), dp(10), dp(18), dp(30));
        dashboard.addView(dashboardBody);
        root.addView(dashboard, new LinearLayout.LayoutParams(-1, 0, 1));

        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        // Some responsive sites reject the legacy Version/4.0 WebView token.
        settings.setUserAgentString(settings.getUserAgentString()
                .replace("; wv", "")
                .replace("Version/4.0 ", ""));
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String host = uri.getHost();
                if ("https".equalsIgnoreCase(uri.getScheme()) && host != null &&
                        (host.equals("lenta.com") || host.endsWith(".lenta.com"))) return false;
                AppUi.openExternal(LentaActivity.this, uri);
                return true;
            }
            @Override public void onPageFinished(WebView view, String url) { scheduleTick(800); }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                if(phase==Phase.IDLE && !showingBrowser)return;
                if (request.isForMainFrame()) {
                    journal.interrupt("Не удалось загрузить сайт Ленты. Проверьте соединение и повторите загрузку.");
                    phase = Phase.IDLE; evaluating = false; handler.removeCallbacks(ticker);
                    say("Не удалось загрузить сайт Ленты. Проверьте соединение. Сохранённые чеки доступны в обзоре."); showDashboard();
                }
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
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
                if (request.isForMainFrame() && response.getStatusCode() >= 400) {
                    journal.interrupt("Сайт Ленты ответил HTTP "+response.getStatusCode()+". Повторите загрузку позже.");
                    phase = Phase.IDLE; evaluating = false; handler.removeCallbacks(ticker);
                    say("Сайт Ленты ответил HTTP "+response.getStatusCode()+". Сохранённые чеки доступны в обзоре.");
                    showDashboard();
                }
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        web.setVisibility(View.GONE);
    }

    private void addButton(LinearLayout row, String label, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setOnClickListener(action);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
        p.setMargins(dp(2), 0, dp(2), 0);
        row.addView(button, p);
    }

    private int dp(int pixels) { return (int)(pixels * getResources().getDisplayMetrics().density + .5f); }
    private void showBrowser() {
        showingBrowser = true;
        dashboard.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
    }
    private void showDashboard() {
        showingBrowser = false;
        web.setVisibility(View.GONE);
        dashboard.setVisibility(View.VISIBLE);
        renderDashboard();
    }
    private void say(String message) { status.setText(message); }

    private void startSync() {
        evaluationId++;unauthorizedPolls=0;sessionRechecks=0;loginSignals=0;
        journal.attempt();
        reviewRequested = false;
        phase = Phase.AUTH;
        evaluating = false;
        attempts = 0;
        showBrowser();
        say("Проверяю вход в личный кабинет Ленты…");
        web.loadUrl(CATEGORIES);
        scheduleTick(1000);
    }

    private void beginSync() {
        historyReloads=0;journal.begin();historyComplete=false;failedReceipts=0;detailRetries=0;
        reviewRequested = false;
        phase = Phase.HISTORY;
        targetIndex = -1;
        receiptCount = 0;
        attempts = 0;
        emptyHistoryPolls = 0;
        historyDiagnostic = "";
        showBrowser();
        say("Считываю магазинные чеки…");
        web.loadUrl(HISTORY);
        scheduleTick(1000);
    }

    private void scheduleTick(long delayMs) {
        handler.removeCallbacks(ticker);
        if (phase != Phase.IDLE) handler.postDelayed(ticker, delayMs);
    }
    private final Runnable ticker = new Runnable() {
        @Override public void run() { tick(); }
    };

    private void tick() {
        if (phase == Phase.IDLE || evaluating) return;
        if(phase!=Phase.AUTH && unauthorizedPolls>0 && ++unauthorizedPolls>12){unauthorizedPolls=0;openLoginPage(false);return;}
        if (phase == Phase.CHECK_SAVED && attempts >= 30) { phase = Phase.IDLE; say("Сохранение не подтверждено. Проверьте выбранные категории на сайте Ленты; повторного сохранения не выполнялось."); return; }
        if (++attempts > 120) {
            stopSync("Не удалось прочитать страницу: " + historyDiagnostic + ". Повторите загрузку; проверенные чеки сохранены.");
            showDashboard();
            return;
        }
        String url = web.getUrl();
        if (!isAccountUrl(url)) {
            if (url == null || "about:blank".equals(url)) { scheduleTick(900); return; }
            if (phase != Phase.AUTH || !"lenta.com".equalsIgnoreCase(Uri.parse(url).getHost())) { openLoginPage(false); return; }
        }
        evaluating = true;
        evalJson(AppUi.raw(this, "login_gate"), auth -> {
            if (auth.optBoolean("formVisible")) { openLoginPage(true); return; }
            if (!isAccountUrl(web.getUrl())) { verifyLogin(auth.optBoolean("loginRequired")); return; }
            if (phase == Phase.AUTH) {
                boolean guest = auth.optBoolean("loginRequired");
                evaluating = true;
                evalJson("window.__esiInspectOnly=true;" + categoriesScript(), data -> {
                    if (data.optBoolean("ready")) { unauthorizedPolls = 0; beginSync(); }
                    else if (guest || unauthorizedPolls > 0 || attempts >= 16) verifyLogin(guest);
                    else { loginSignals = 0; scheduleTick(900); }
                });
                return;
            }
            if (auth.optBoolean("loginRequired")) { openLoginPage(false); return; }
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
        say(loginRequired ? (checkingSaved ? "Сохранение не подтверждено. " : "") + "Войдите в личный кабинет Ленты, затем нажмите «Обновить»."
                : "Открываю сайт Ленты. Для загрузки покупок нажмите «Обновить».");
        if (!formAlreadyVisible) AppUi.openLogin(this, web, handler, "https://lenta.com/", () -> phase == Phase.IDLE);
    }

    private void readCurrentPage() {
        if (phase == Phase.IDLE) return;
        evaluating = true;
        if (phase == Phase.HISTORY) evalJson(HISTORY_JS, new Result() {
            @Override public void accept(JSONObject data) { processHistory(data); }
        });
        else if (phase == Phase.DETAIL) evalJson(DETAIL_JS, new Result() {
            @Override public void accept(JSONObject data) { processDetail(data); }
        });
        else if (phase == Phase.CATEGORIES) evalJson(categoriesScript(), new Result() {
            @Override public void accept(JSONObject data) { processCategories(data); }
        });
        else if (phase == Phase.VERIFY) evalJson(categoriesScript(), this::verifyConfirmedCategories);
        else if (phase == Phase.CHECK_SAVED) {
            String month = java.time.YearMonth.parse(approvedPeriod).format(
                    java.time.format.DateTimeFormatter.ofPattern("LLLL", java.util.Locale.forLanguageTag("ru")));
            String summary = AppUi.raw(this, "lenta_saved").replace("__MONTH__", JSONObject.quote(month));
            evalJson(summary, this::checkSavedCategories);
        }
    }

    private static boolean isAccountUrl(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        String path = uri.getPath();
        return "https".equalsIgnoreCase(uri.getScheme()) && "lenta.com".equalsIgnoreCase(uri.getHost())
                && path != null && (path.startsWith("/my-account/") || path.startsWith("/my-account-mobile/"));
    }

    private interface Result { void accept(JSONObject data); }
    private void evalJson(String script, final Result callback) {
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
                callback.accept(new JSONObject((String)inner));
            } catch (Exception error) {
                historyDiagnostic = "ошибка чтения страницы: " + error.getClass().getSimpleName();
                scheduleTick(900);
            }
        });
    }

    private int historyReloads;
    private void processHistory(JSONObject data) {
        if(data.optBoolean("technicalError")) {
            if (++historyReloads > 2) {
                stopSync("Ошибка сайта Ленты. Чеки сохранены. Повторите обновление позже.");
                showDashboard(); return;
            }
            say("Ошибка сайта Ленты. Повторяю загрузку истории…");
            final int retryIndex=targetIndex;
            final long retryGeneration=evaluationId;
            handler.postDelayed(() -> {
                if(phase!=Phase.HISTORY || targetIndex!=retryIndex || evaluationId!=retryGeneration || isFinishing() || isDestroyed()) return;
                web.loadUrl(HISTORY); scheduleTick(1800);
            }, 2500L * historyReloads);
            return;
        }
        if (data.optBoolean("switching")) {
            say("Переключаю историю на вкладку «Магазины»…");
            scheduleTick(1200);
            return;
        }
        if (data.optBoolean("scrolling")) {
            say("Загружаю чеки ниже на странице…");
            scheduleTick(1300);
            return;
        }
        if (!data.optBoolean("ready")) { scheduleTick(900); return; }
        unauthorizedPolls=0;
        prefs().edit().putBoolean("history_limit_three_months", data.optBoolean("limit")).apply();
        int count = data.optInt("count");
        boolean more = data.optBoolean("more");
        historyDiagnostic = "вкладка «Магазины»: " + (data.optBoolean("shopFound") ? "найдена" : "не найдена")
                + ", чеков: " + count + ", источник: " + data.optString("source")
                + ", пустая история: " + data.optBoolean("empty");
        if (count == 0 && !data.optBoolean("shopClicked")) {
            say("Ищу вкладку «Магазины»…");
            scheduleTick(900);
            return;
        }
        if (more && (targetIndex < 0 || count <= targetIndex)) {
            say("Загружаю историю: найдено чеков " + count + "…");
            web.evaluateJavascript("(function(){var b=Array.from(document.querySelectorAll('button')).find(function(x){var r=x.getBoundingClientRect();return r.width>0&&r.height>0&&x.textContent.trim()==='Показать ещё'});if(b&&!b.disabled){b.scrollIntoView({block:'center'});b.click()}})()", null);
            scheduleTick(1300);
            return;
        }
        if (targetIndex < 0) {
            if (count == 0) {
                if (!data.optBoolean("shopActive") || !data.optBoolean("empty") || ++emptyHistoryPolls < 5) {
                    say("Проверяю магазинные покупки: пока 0 чеков…");
                    scheduleTick(900);
                    return;
                }
            }
            receiptCount = count;
            journal.found(count);
            targetIndex = 0;
            attempts = 0;
        }
        if (targetIndex >= receiptCount) { finishImport(); return; }
        if (count <= targetIndex) { scheduleTick(900); return; }
        phase = Phase.DETAIL;
        say("Чек " + (targetIndex + 1) + " из " + receiptCount + "…");
        evalJson(AppUi.raw(this,"lenta_summary").replace("__INDEX__",String.valueOf(targetIndex)),summary->{
        pendingSummary=summary;
        if(journal.reusable(summary,receipts)){journal.reused();advanceReceipt(false);return;}
        if ("links".equals(data.optString("source"))) {
            web.evaluateJavascript("(function(){var a=Array.from(document.querySelectorAll('a[href*=\"/order/shop/\"]')).filter(function(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0}).filter(function(e,i,all){return all.findIndex(function(x){return x.href===e.href})===i});if(a[" + targetIndex + "])a[" + targetIndex + "].click()})()", null);
        } else {
            web.evaluateJavascript("Array.from(document.querySelectorAll('.purchases-item')).filter(function(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0})[" + targetIndex + "].click()", null);
        }
        scheduleTick(1100);
        });
    }

    private void processDetail(JSONObject data) {
        String url=data.optString("url");
        boolean targetMatches=url.contains("/order/shop/") && (pendingSummary==null || pendingSummary.optString("actualUrl").isEmpty() || url.equals(pendingSummary.optString("actualUrl")));
        if (!data.optBoolean("ready") || !targetMatches) {
            if(attempts>=18){
                if(++detailRetries<=2){attempts=0;phase=Phase.HISTORY;web.loadUrl(HISTORY);scheduleTick(1800);return;}
                failedReceipts++;journal.failed();advanceReceipt();return;
            }
            scheduleTick(850);return;
        }
        JSONArray refreshed=new JSONArray();boolean exists=false;
        for(int i=0;i<receipts.length();i++){
            JSONObject old=receipts.optJSONObject(i);
            if(old!=null && url.equals(old.optString("url"))){refreshed.put(data);exists=true;}else if(old!=null)refreshed.put(old);
        }
        if(!exists)refreshed.put(data);receipts=refreshed;
        prefs().edit().putString(PREFS+"_receipts",receipts.toString()).apply();
        journal.read(pendingSummary,data);advanceReceipt();
    }
    private void advanceReceipt(){advanceReceipt(true);}
    private void advanceReceipt(boolean reload){
        // Limit consecutive failures for one list position, not unrelated errors across the whole import.
        historyReloads=0;
        targetIndex++;attempts=0;detailRetries=0;phase=Phase.HISTORY;
        if(targetIndex>=receiptCount)finishImport();else if(reload){web.loadUrl(HISTORY);scheduleTick(1100);}else scheduleTick(60);
    }
    private void finishImport(){
        historyComplete=failedReceipts==0;
        if(historyComplete) receipts=journal.reconcile(receipts,PREFS+"_receipts");
        journal.finish(historyComplete);openCategories();
    }

    private void openCategories() {
        phase = Phase.CATEGORIES;
        attempts = 0;
        say("Считываю доступные категории Ленты…");
        web.loadUrl(CATEGORIES);
        scheduleTick(1100);
    }

    private void processCategories(JSONObject data) {
        if (!data.optBoolean("ready")) { scheduleTick(900); return; }
        unauthorizedPolls=0;
        categories = data.optJSONArray("items");
        if (categories == null) categories = new JSONArray();
        categoryMonth = data.optString("month");
        categoriesReadOnly = data.optBoolean("readOnly");
        categoriesChecked = java.time.LocalDate.now().toString();
        journal.categoriesChecked();
        prefs().edit()
                .putString(PREFS + "_categories", categories.toString())
                .putString(PREFS + "_month", categoryMonth).putString(PREFS + "_checked", categoriesChecked)
                .putBoolean(PREFS + "_read_only", categoriesReadOnly).apply();
        CatalogReports.offer(this, "lenta", receipts);
        phase = Phase.IDLE;
        say(categoriesReadOnly ? "Действующие категории обновлены. Новый выбор пока недоступен." : "Готово: рекомендации рассчитаны. Выбор требует вашего подтверждения.");
        showDashboard();
        if (reviewRequested) { reviewRequested = false; reviewCategories(); }
    }

    private boolean categoriesFresh() { return CashbackPeriod.fresh(categoriesChecked, categoryMonth, java.time.LocalDate.now()); }
    private void reviewCategories() {
        if(!historyComplete || !journal.complete()){say("Сначала завершите загрузку истории за 90 дней. Проверенные чеки сохранены.");return;}
        if (categoriesReadOnly) { say("Лента показывает действующие категории. Новый выбор пока недоступен."); return; }
        if (!categoriesFresh()) { say("Период категорий не определён или устарел. Проверьте доступный период на сайте Ленты."); showBrowser(); return; }
        reviewedDate = java.time.LocalDate.now();
        reviewedSignature = CategoryConfirmation.signature(categories, categoryMonth, 5, reviewedDate);
        CategoryConfirmation.show(this, "Лента", categoryMonth, RecommendationEngine.rank(analysisReceipts(), categories), 5, 5, names -> {
            confirmedNames = names; phase = Phase.VERIFY; attempts = 0;
            say("Проверяю период и условия перед сохранением выбора…"); showBrowser(); scheduleTick(100);
        });
    }
    private void verifyConfirmedCategories(JSONObject data) {
        if (!data.optBoolean("ready")) { scheduleTick(900); return; }
        if (data.optBoolean("readOnly")) { reviewRequested = false; processCategories(data); return; }
        JSONArray current = data.optJSONArray("items");
        if (current == null || !reviewedDate.equals(java.time.LocalDate.now()) ||
                !reviewedSignature.equals(CategoryConfirmation.signature(current, data.optString("month"), 5, java.time.LocalDate.now()))) {
            reviewRequested = true; processCategories(data); return;
        }
        approvedPeriod = CashbackPeriod.key(data.optString("month"), java.time.LocalDate.now());
        phase = Phase.IDLE; applyRecommendedCategories(confirmedNames);
    }
    private void applyRecommendedCategories(JSONArray names) {
        say("Сохраняю подтверждённые категории Ленты…");
        String script = AppUi.raw(this, "lenta_apply").replace("__NAMES__", names.toString());
        evaluating = true;
        evalJson(script, data -> {
            if (data.optInt("count") != names.length()) {
                phase = Phase.IDLE;
                say("Выбор не отправлен: не удалось найти все подтверждённые категории на сайте Ленты.");
                return;
            }
            phase = Phase.CHECK_SAVED; attempts = 0; saveVerificationReloaded = false;
            say("Проверяю, приняла ли Лента подтверждённый выбор…");
            scheduleTick(1000);
        });
    }

    private void checkSavedCategories(JSONObject data) {
        if (data.optBoolean("ready") && CategoryConfirmation.saved(data, confirmedNames, approvedPeriod)) {
            reviewRequested = false;
            phase = Phase.IDLE;
            showDashboard();
            say("Сохранение подтверждено: сайт показывает выбранные категории за " + approvedPeriod + ".");
            return;
        }
        if (!saveVerificationReloaded && attempts >= 12) {
            evaluating = true;
            evalJson("JSON.stringify(window.__esiLentaApplied || {})", status -> {
                String state = status.optString("state");
                if ("not-sent".equals(state)) {
                    phase = Phase.IDLE;
                    say("Выбор не отправлен: кнопка сохранения на сайте Ленты не стала доступна.");
                } else if ("confirmed".equals(state) || "submitted".equals(state) && attempts >= 20) {
                    saveVerificationReloaded = true;
                    web.loadUrl(LOYALTY);
                    scheduleTick(1800);
                } else scheduleTick(1200);
            });
        } else scheduleTick(1200);
    }

    private JSONArray analysisReceipts() {
        try (CatalogDictionary catalog = new CatalogDictionary(this)) {
            return catalog.forAnalysis("lenta", receipts);
        } catch (Exception unavailable) { return receipts; }
    }
    private void renderDashboard() {
        if (dashboardBody == null) return;
        dashboardDate = java.time.LocalDate.now();
        dashboardBody.removeAllViews();
        addText(categoriesReadOnly ? "Действующие категории — Лента" : "Рекомендованные категории — Лента", 23, true);
        addText("Для загрузки актуальных чеков и категорий нажмите «Обновить». Если потребуется вход, откроется личный кабинет Ленты. История хранится на устройстве. Отправка названий для справочника управляется в разделе «Данные и конфиденциальность».", 15, false);
        addText("Сохранено чеков: " + receipts.length() + ". Доступно категорий: " + categories.length() + ".", 15, false);
        if (!categoryMonth.isEmpty()) addText(categoryMonth, 16, true);
        ImportStatusView.append(this,dashboardBody,journal,receipts,categoriesChecked,this::startSync);

        boolean fresh = categoriesFresh();
        if (!fresh) addText("Категории требуют обновления для текущего месяца. Старые ставки не используются для рекомендаций.", 15, true);
        boolean historyReady=historyComplete && journal.complete();
        if(!historyReady)addText("Рекомендации появятся после полной проверки истории. Нажмите «Повторить загрузку».",15,true);
        JSONArray analyzed = analysisReceipts();
        List<RecommendationEngine.Recommendation> ranked = RecommendationEngine.rank(analyzed, fresh && historyReady ? categories : new JSONArray());
        int shown = 0;
        double totalBenefit=0;
        for (RecommendationEngine.Recommendation r : ranked) {
            if (!r.recommended) continue;
            if (shown >= 5) break;
            shown++;
            totalBenefit+=r.contribution;
            addText(shown + ". " + r.name + " — " + money(r.spend) + " ₽ за последние 90 дней", 17, true);
            addText("Ставка " + format(r.rate) + "% · вклад в набор ≈ " + money(r.contribution) + " ₽ · позиций в чеках: " + r.items, 13, false);
            RecommendationDetails.add(this,dashboardBody,r,ranked,analyzed,categories,5);
        }
        if(shown>0)addText("Расчётная выгода набора на покупках за 90 дней: ≈ " + money(totalBenefit) + " ₽ без повторного учёта одного товара. Приоритет — сначала наиболее выгодные категории; доступность зависит от уровня Ленты.",14,false);
        if (shown == 0) addText("Пока нет данных для рекомендации. Откройте «Ленту» и обновите историю.", 16, false);
        addText("Обновление рассчитывает рекомендации. Сохранение выбора выполняется после вашего подтверждения. Для анализа используются последние 90 календарных дней, включая сегодня; доступность чеков зависит от сайта магазина.", 14, false);

        Button select = new Button(this);
        select.setText(categoriesReadOnly ? "Проверить доступность выбора" : "Установить категории кэшбэка");
        select.setAllCaps(false);
        select.setOnClickListener(v -> {
            reviewRequested = true;
            phase = Phase.CATEGORIES;
            attempts = 0;
            say("Проверяю доступные категории Ленты…");
            showBrowser();
            web.loadUrl(CATEGORIES);
            scheduleTick(1000);
        });
        select.setMinHeight(dp(54));
        dashboardBody.addView(select, new LinearLayout.LayoutParams(-1, -2));
        Button refresh = new Button(this); refresh.setText("Обновить категории кэшбэка из магазина"); refresh.setAllCaps(false);
        refresh.setOnClickListener(v -> { reviewRequested = false; showBrowser(); openCategories(); });
        refresh.setMinHeight(dp(54));
        dashboardBody.addView(refresh, new LinearLayout.LayoutParams(-1, -2));
        java.time.LocalDate today = java.time.LocalDate.now();
        boolean siteLimit = prefs().getBoolean("history_limit_three_months", false);
        PurchaseStatisticsView.addEntry(this, dashboardBody, "Лента", receipts, fresh ? categories : new JSONArray(),
                SecurePreferences.open(this, "lenta_purchase_report_v1"), AnalysisWindow.start(today), today,
                siteLimit ? today.minusMonths(3).plusDays(1) : null,
                siteLimit ? "Лента показывает историю за последние три месяца." : "");
        addText("Неофициальное приложение. Не связано с «Лентой».", 12, false);
        addText("© 2026 ESI.Company", 12, false);
    }

    private String format(double value) { return String.format(new Locale("ru", "RU"), "%,.0f", value); }
    private String money(double value) { return String.format(new Locale("ru", "RU"), "%,.2f", value); }
    private SharedPreferences prefs() { return SecurePreferences.open(this, "MainActivity"); }
    private void addText(String text, int size, boolean strong) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(strong ? Color.rgb(15, 44, 88) : Color.rgb(54, 65, 82));
        view.setPadding(0, dp(strong ? 12 : 5), 0, dp(5));
        dashboardBody.addView(view, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void stopSync(String message){
        journal.interrupt(message);unauthorizedPolls=0;evaluationId++;phase=Phase.IDLE;evaluating=false;reviewRequested=false;confirmedNames=null;
        handler.removeCallbacks(ticker);say(message);
    }
    private void navigate(boolean leave){AppUi.navigateStore(this,phase.name(),leave,()->stopSync("Обновление остановлено. Проверенные чеки сохранены."),this::showDashboard);}
    @Override public void onBackPressed(){navigate(true);}
    @Override protected void onDestroy(){
        if(journal!=null && journal.running())journal.interrupt("Обновление прервано. Проверенные чеки сохранены.");
        handler.removeCallbacks(ticker);if(web!=null)web.destroy();super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        if (dashboardBody != null && !showingBrowser && !java.time.LocalDate.now().equals(dashboardDate)) renderDashboard();
    }
}
