package ru.local.lentacashback;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class PurchaseStatisticsView {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    static void addEntry(Activity activity, LinearLayout parent, String store, JSONArray receipts,
                         JSONArray categories, SharedPreferences prefs, LocalDate start, LocalDate end,
                         LocalDate siteStart, String siteNotice) {
        AppUi.button(activity, parent, "Ваши покупки за период", () -> {
            android.app.Dialog screen = new android.app.Dialog(activity, android.R.style.Theme_Material_Light_NoActionBar);
            android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
            scroll.setBackgroundColor(Color.rgb(246, 248, 252));
            LinearLayout body = new LinearLayout(activity);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(activity, 18), dp(activity, 12), dp(activity, 18), dp(activity, 28));
            scroll.addView(body, new android.widget.FrameLayout.LayoutParams(AppUi.contentWidth(activity), -2,
                    android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL));
            screen.setContentView(scroll);
            AppUi.button(activity, body, "Назад", screen::dismiss);
            text(activity, body, store + " · Ваши покупки за период", 23, true);
            if (!siteNotice.isEmpty()) text(activity, body, siteNotice, 14, false);
            LocalDate earliest = siteStart != null && siteStart.isAfter(start) ? siteStart : start;
            if (earliest.isAfter(end)) text(activity, body, "В пределах 90 дней сайт не предоставляет историю покупок.", 15, false);
            else append(activity, body, receipts, categories, prefs, earliest, end, CatalogProduct.chainForStore(store));
            screen.show();
            screen.getWindow().setLayout(-1, -1);
        });
    }

    static LocalDate siteStart(SharedPreferences prefs) {
        try { return LocalDate.parse(prefs.getString("history_site_start", "")); }
        catch (java.time.format.DateTimeParseException ignored) { return null; }
    }

    static void append(Activity activity, LinearLayout parent, JSONArray receipts, JSONArray categories,
                       SharedPreferences prefs, LocalDate defaultStart, LocalDate defaultEnd, String chain) {
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        parent.addView(panel);
        render(activity, panel, receipts, categories, prefs, defaultStart, defaultEnd, chain);
        // Demo receipts have no retailer or live catalog.
        if (chain.isEmpty()) return;
        String before;
        try (CatalogDictionary catalog = new CatalogDictionary(activity)) { before = catalog.analysisRevision(chain); }
        catch (RuntimeException unavailable) { before = ""; }
        final String[] revision = {before};
        Runnable update = () -> {
            if (activity.isFinishing() || !panel.isAttachedToWindow()) return;
            try (CatalogDictionary catalog = new CatalogDictionary(activity)) {
                String latest = catalog.analysisRevision(chain);
                if (!revision[0].equals(latest)) {
                    render(activity, panel, receipts, categories, prefs, defaultStart, defaultEnd, chain);
                    revision[0] = latest;
                }
            } catch (RuntimeException unavailable) { android.util.Log.w("CatalogDictionary", "Catalog storage unavailable"); }
        };
        CatalogDictionary.refresh(activity, chain, update);
        panel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            private final Runnable watch = new Runnable() {
                @Override public void run() { update.run(); panel.postDelayed(this, 3000); }
            };
            { if (panel.isAttachedToWindow()) panel.post(watch); }
            @Override public void onViewAttachedToWindow(View view) { panel.post(watch); }
            @Override public void onViewDetachedFromWindow(View view) { panel.removeCallbacks(watch); }
        });
    }

    private static void render(Activity activity, LinearLayout panel, JSONArray receipts, JSONArray categories,
                               SharedPreferences prefs, LocalDate defaultStart, LocalDate defaultEnd, String chain) {
        boolean magnit = "magnit".equals(chain);
        panel.removeAllViews();
        LocalDate savedStart = defaultStart, savedEnd = defaultEnd;
        try {
            savedStart = LocalDate.parse(prefs.getString("purchase_report_start", defaultStart.toString()));
            savedEnd = LocalDate.parse(prefs.getString("purchase_report_end", defaultEnd.toString()));
            if (savedStart.isBefore(defaultStart)) savedStart = defaultStart;
            if (savedEnd.isAfter(defaultEnd)) savedEnd = defaultEnd;
            if (savedEnd.isAfter(LocalDate.now())) savedEnd = LocalDate.now();
            if (savedStart.isAfter(savedEnd)) { savedStart = defaultStart; savedEnd = defaultEnd; }
        } catch (Exception invalidPeriod) { savedStart = defaultStart; savedEnd = defaultEnd; }
        final LocalDate start = savedStart, end = savedEnd;
        text(activity, panel, magnit ? "Покупки по категориям" : "Покупки по категориям кэшбэка", 21, true);
        text(activity, panel, "Период отчёта: " + DATE.format(start) + " — " + DATE.format(end), 15, true);
        LinearLayout dates = new LinearLayout(activity);
        panel.addView(dates);
        button(activity, dates, "С " + DATE.format(start), () -> pickDate(activity, start, defaultStart, end, chosen -> {
            prefs.edit().putString("purchase_report_start", chosen.toString()).putString("purchase_report_end", end.toString()).apply();
            render(activity, panel, receipts, categories, prefs, defaultStart, defaultEnd, chain);
        }), true);
        button(activity, dates, "По " + DATE.format(end), () -> pickDate(activity, end, start, defaultEnd, chosen -> {
            prefs.edit().putString("purchase_report_start", start.toString()).putString("purchase_report_end", chosen.toString()).apply();
            render(activity, panel, receipts, categories, prefs, defaultStart, defaultEnd, chain);
        }), true);
        button(activity, panel, "Сбросить период", () -> {
            prefs.edit().remove("purchase_report_start").remove("purchase_report_end").apply();
            render(activity, panel, receipts, categories, prefs, defaultStart, defaultEnd, chain);
        }, false);

        JSONArray analyzed = receipts;
        if (!chain.isEmpty()) try (CatalogDictionary catalog = new CatalogDictionary(activity)) { analyzed = catalog.forAnalysis(chain, receipts); }
        catch (Exception unavailable) { text(activity, panel, "Не удалось прочитать уточнённые названия. Показаны сохранённые названия чеков.", 13, false); }
        List<PurchaseTotals.Receipt> parsed = new ArrayList<>();
        for (int r = 0; r < analyzed.length(); r++) {
            JSONObject receipt = analyzed.optJSONObject(r);
            if (receipt == null) continue;
            List<PurchaseTotals.Item> items = new ArrayList<>();
            JSONArray rows = receipt.optJSONArray("items");
            if (rows != null) for (int i = 0; i < rows.length(); i++) {
                JSONObject item = rows.optJSONObject(i);
                if (item == null) continue;
                String label = item.optString("catalogName", item.optString("name"));
                String id = CatalogProduct.productId(chain, item.optString("productId"));
                if (!id.isEmpty() && "Товар без названия".equals(label))
                    label = "Артикул Ашана " + id + " (название недоступно)";
                items.add(new PurchaseTotals.Item(label, item.optDouble("paid", 0)));
            }
            String id = receipt.optString("url");
            try {
                String popupId = android.net.Uri.parse(id).getQueryParameter("popup_id");
                if (popupId != null && !popupId.isEmpty()) id = "pyaterochka:" + popupId;
            } catch (Exception ignored) {}
            parsed.add(new PurchaseTotals.Receipt(id, receipt.optString("date"), items, receipt.has("paid") ? receipt.optDouble("paid") : null, receipt.optInt("roundingCents")));
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < categories.length(); i++) {
            JSONObject category = categories.optJSONObject(i);
            if (category != null && !CashbackRules.isBase(category.optString("name"))) names.add(category.optString("name"));
        }
        PurchaseTotals.Report report = PurchaseTotals.calculate(parsed, names, start, end);
        if (report.unitemizedReceipts > 0) {
            text(activity, panel, "Сумма операций: " + money(report.paymentCents), 20, true);
            text(activity, panel, "Товары с детализацией: " + money(report.totalCents), 18, true);
            text(activity, panel, "Без товарной детализации: " + report.unitemizedReceipts + " операций на " + money(report.unitemizedCents) + ". Эти суммы учтены в итоге операций, но не распределены по категориям.", 14, false);
        } else text(activity, panel, "Сумма товаров: " + money(report.totalCents), 20, true);
        if (report.roundingReceipts > 0) text(activity, panel, "Разница между суммами строк и итогами сайта: " + money(report.roundingCents) + " в " + report.roundingReceipts + " чеках. Цены товаров сохранены как на сайте; сумма операций берётся из поля «Итого».", 14, false);
        text(activity, panel, (report.unitemizedReceipts > 0 ? "Операций за период: " : "Чеков за период: ") + report.receiptCount + " · позиций: " + report.itemCount, 14, false);
        if (report.earliest != null) text(activity, panel, "Сохранённые чеки: " + DATE.format(report.earliest) + " — " + DATE.format(report.latest), 13, false);
        text(activity, panel, "Расчёт по сохранённым чекам и категориям кэшбэка этого магазина. Для актуальных данных нажмите «Обновить».", 13, false);
        if (report.undatedReceipts > 0) text(activity, panel, "Чеки без корректной даты исключены: " + report.undatedReceipts + ".", 13, false);
        if (report.receiptCount == 0) text(activity, panel, "В выбранном периоде нет сохранённых чеков.", 15, false);
        if (report.categories.isEmpty()) text(activity, panel, "Категории кэшбэка пока не загружены. Обновите данные магазина.", 15, false);
        appendReceipts(activity, panel, parsed, start, end);
        List<PurchaseTotals.CategoryTotal> empty = new ArrayList<>();
        for (PurchaseTotals.CategoryTotal category : report.categories) {
            if (category.items == 0) empty.add(category);
            else categoryRow(activity, panel, category);
        }
        if (report.unmatchedItems > 0) {
            text(activity, panel, "Без подходящей категории кэшбэка — " + money(report.unmatchedCents), 16, true);
            java.util.Map<String, String> dictionary = java.util.Collections.emptyMap(), rules = java.util.Collections.emptyMap();
            if (!chain.isEmpty()) try (CatalogDictionary catalog = new CatalogDictionary(activity)) { dictionary = catalog.products(chain); rules = catalog.rules(chain); }
            catch (RuntimeException unavailable) { text(activity, panel, "Сохранённый товарный справочник недоступен. Закройте и откройте отчёт.", 13, false); }
            text(activity, panel, "Товарные группы этой сети", 15, true);
            for (PurchaseTotals.CategoryTotal category : CatalogMerchandise.group(chain, report.unmatchedProducts, dictionary, rules)) categoryRow(activity, panel, category);
        }
        if (report.overlappingItems > 0) text(activity, panel, "Есть товары, подходящие к нескольким категориям. Суммы строк не складываются; общий итог учитывает каждый товар один раз.", 13, false);
        if (!empty.isEmpty()) {
            LinearLayout zeroRows = new LinearLayout(activity);
            zeroRows.setOrientation(LinearLayout.VERTICAL);
            zeroRows.setVisibility(View.GONE);
            button(activity, panel, "Категории без покупок (" + empty.size() + ")", () ->
                    zeroRows.setVisibility(zeroRows.getVisibility() == View.GONE ? View.VISIBLE : View.GONE), false);
            panel.addView(zeroRows);
            for (PurchaseTotals.CategoryTotal category : empty) categoryRow(activity, zeroRows, category);
        }
    }

    private static void appendReceipts(Activity activity, LinearLayout panel,
                                       List<PurchaseTotals.Receipt> receipts, LocalDate start, LocalDate end) {
        List<PurchaseTotals.Receipt> visible = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (PurchaseTotals.Receipt receipt : receipts) {
            try {
                LocalDate date = LocalDate.parse(receipt.date);
                if (!date.isBefore(start) && !date.isAfter(end) && (receipt.id.isEmpty() || seen.add(receipt.id))) visible.add(receipt);
            } catch (java.time.format.DateTimeParseException ignored) {}
        }
        if (visible.isEmpty()) return;
        visible.sort((left, right) -> right.date.compareTo(left.date));
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setVisibility(View.GONE);
        button(activity, panel, "Чеки и состав покупок (" + visible.size() + ")", () -> {
            if (list.getVisibility() == View.VISIBLE) { list.setVisibility(View.GONE); return; }
            if (list.getChildCount() == 0) for (PurchaseTotals.Receipt receipt : visible) {
                LinearLayout detail = new LinearLayout(activity);
                detail.setOrientation(LinearLayout.VERTICAL);
                detail.setVisibility(View.GONE);
                String label = DATE.format(LocalDate.parse(receipt.date));
                if (receipt.paidCents != null) label += " · " + money(receipt.paidCents);
                button(activity, list, label, () -> {
                    if (detail.getVisibility() == View.VISIBLE) { detail.setVisibility(View.GONE); return; }
                    if (detail.getChildCount() == 0) {
                        if (receipt.items.isEmpty()) text(activity, detail, "Товарная детализация недоступна.", 14, false);
                        for (PurchaseTotals.Item item : receipt.items) {
                            text(activity, detail, item.name + " — " + money(item.cents), 14, false);
                        }
                    }
                    detail.setVisibility(View.VISIBLE);
                }, false);
                list.addView(detail);
            }
            list.setVisibility(View.VISIBLE);
        }, false);
        panel.addView(list);
    }

    private interface ChosenDate { void accept(LocalDate date); }
    private static void pickDate(Activity activity, LocalDate initial, LocalDate min, LocalDate max, ChosenDate chosen) {
        DatePickerDialog dialog = new DatePickerDialog(activity, (view, year, month, day) ->
                chosen.accept(LocalDate.of(year, month + 1, day)), initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
        if (min != null) dialog.getDatePicker().setMinDate(min.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        dialog.getDatePicker().setMaxDate(max.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        dialog.show();
    }

    private static void categoryRow(Activity activity, LinearLayout panel, PurchaseTotals.CategoryTotal category) {
        text(activity, panel, category.name + " — " + money(category.cents), 16, true);
        text(activity, panel, "Позиций в чеках: " + category.items, 13, false);
        if (!category.products.isEmpty()) products(activity, panel, category.products);
    }

    private static void products(Activity activity, LinearLayout panel, java.util.Map<String, PurchaseTotals.ProductTotal> products) {
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setVisibility(View.GONE);
        button(activity, panel, "Товары (" + products.size() + ")", () ->
                rows.setVisibility(rows.getVisibility() == View.GONE ? View.VISIBLE : View.GONE), false);
        panel.addView(rows);
        for (PurchaseTotals.ProductTotal product : PurchaseTotals.sortedProducts(products)) {
            text(activity, rows, product.name + " — " + money(product.cents), 14, false);
            text(activity, rows, "Позиций в чеках: " + product.items, 12, false);
        }
    }

    private static String money(long cents) { return String.format(new Locale("ru", "RU"), "%,.2f ₽", cents / 100.0); }
    private static void text(Activity activity, LinearLayout parent, String value, int size, boolean strong) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(strong ? Color.rgb(15, 44, 88) : Color.rgb(54, 65, 82));
        view.setPadding(0, dp(activity, strong ? 12 : 4), 0, dp(activity, 4));
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private static void button(Activity activity, LinearLayout parent, String label, Runnable action, boolean weighted) {
        Button button = new Button(activity);
        button.setText(label);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        parent.addView(button, weighted ? new LinearLayout.LayoutParams(0, -2, 1) : new LinearLayout.LayoutParams(-1, -2));
    }

    private static int dp(Activity activity, int value) { return (int) (value * activity.getResources().getDisplayMetrics().density + .5f); }
}
