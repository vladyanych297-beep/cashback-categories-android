package ru.local.lentacashback;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Artificial in-memory data. This activity never constructs a WebView or opens a store. */
public final class DemoActivity extends Activity {
    private int store;
    private int monthOffset;
    private String approved = "";
    private static final String[] STORES = {"Лента", "Магнит", "Пятёрочка"};
    private static final String[] NAMES = {"Молоко и сливки", "Сыры", "Вода", "Йогурты", "Кофе, какао", "Сладости"};
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) { store = state.getInt("store"); monthOffset = state.getInt("month"); approved = state.getString("approved", ""); }
        render();
    }
    @Override public void onSaveInstanceState(Bundle state) { super.onSaveInstanceState(state); state.putInt("store", store); state.putInt("month", monthOffset); state.putString("approved", approved); }
    private String month() { return "Категории на " + LocalDate.now().plusMonths(monthOffset).format(DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"))); }
    private JSONArray categories() {
        JSONArray result = new JSONArray();
        try { for (int i = 0; i < NAMES.length; i++) result.put(new JSONObject().put("name", NAMES[i]).put("rate", 5 + ((i + monthOffset + store) % 4) * 5)); }
        catch (Exception error) { throw new IllegalStateException(error); }
        return result;
    }
    static JSONArray receipts() {
        JSONArray result = new JSONArray();
        String[] products = {"Молоко пастеризованное 3,2%", "Сыр Гауда", "Вода питьевая", "Йогурт натуральный", "Кофе зерновой", "Шоколад молочный"};
        try {
            for (int day = 1; day <= 12; day++) {
                JSONArray rows = new JSONArray();
                for (int i = 0; i < products.length; i++) rows.put(new JSONObject().put("name", products[i]).put("paid", (i + 1) * 45.5 + day));
                result.put(new JSONObject().put("url", "demo:" + day).put("date", LocalDate.now().minusDays(day * 4).toString()).put("items", rows));
            }
        } catch (Exception error) { throw new IllegalStateException(error); }
        return result;
    }
    private void render() {
        LinearLayout root = AppUi.page(this);
        AppUi.text(this, root, "Демонстрация · " + STORES[store], 25);
        AppUi.text(this, root, "Вымышленные чеки и ставки. Вход не требуется. Выбор в этом режиме не отправляется в магазины.", 15);
        AppUi.button(this, root, "На главный экран", this::finish);
        LinearLayout tabs = new LinearLayout(this); root.addView(tabs);
        for (int i = 0; i < STORES.length; i++) {
            final int index = i;
            android.widget.Button button = new android.widget.Button(this); button.setText(STORES[i]); button.setTextSize(12); button.setAllCaps(false);
            button.setOnClickListener(v -> { store = index; approved = ""; render(); }); tabs.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        AppUi.text(this, root, month(), 20);
        JSONArray categories = categories(), receipts = receipts();
        List<RecommendationEngine.Recommendation> ranked = RecommendationEngine.rank(receipts, categories);
        TextView status = AppUi.text(this, root, approved.isEmpty() ? "Выбор требует вашего подтверждения." : approved, 15);
        for (int i = 0; i < 5 && i < ranked.size(); i++) {
            RecommendationEngine.Recommendation row = ranked.get(i);
            AppUi.text(this, root, String.format(new Locale("ru"), "%d. %s · %.0f%%\nПокупки %,.2f ₽ · оценка кэшбэка %,.2f ₽", i + 1, row.name, row.rate, row.spend, row.score), 16);
            if(row.recommended)RecommendationDetails.add(this,root,row,ranked,receipts,categories,5);
        }
        AppUi.button(this, root, "Проверить и подтвердить выбор", () -> CategoryConfirmation.show(this, STORES[store] + " · демо", month(), ranked, 5, store == 1 ? 1 : 5, names -> {
            approved = "Демонстрационный выбор подтверждён: " + names.toString() + ". В магазин ничего не отправлено."; status.setText(approved); status.post(()->status.requestRectangleOnScreen(new android.graphics.Rect(0,0,status.getWidth(),status.getHeight()),true));
        }));
        AppUi.button(this, root, monthOffset == 0 ? "Показать смену месяца" : "Вернуться к текущему месяцу", () -> {
            monthOffset = monthOffset == 0 ? 1 : 0; approved = "Месяц и ставки изменились. Требуется новое подтверждение выбора."; render();
        });
        PurchaseStatisticsView.append(this, root, receipts, categories, SecurePreferences.open(this, "demo_report"), AnalysisWindow.start(LocalDate.now()), LocalDate.now(), false);
        AppUi.text(this, root, "© 2026 ESI.Company · демонстрационные данные", 12);
    }
}
