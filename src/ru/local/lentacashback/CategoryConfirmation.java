package ru.local.lentacashback;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

final class CategoryConfirmation {
    interface Approved { void accept(JSONArray names); }
    static boolean saved(JSONObject data, JSONArray approved, String period) {
        JSONArray items = data.optJSONArray("items");
        List<String> expected = new ArrayList<>(), actual = new ArrayList<>();
        if (items == null || approved == null) return false;
        for (int i = 0; i < approved.length(); i++) expected.add(approved.optString(i));
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null && item.optBoolean("selected")) actual.add(item.optString("name"));
        }
        return SelectionResult.saved(period, CashbackPeriod.key(data.optString("month"), java.time.LocalDate.now()), data.optBoolean("readOnly"), expected, actual);
    }
    static String signature(JSONArray categories, String period, int limit, java.time.LocalDate checked) {
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < categories.length(); i++) {
            JSONObject row = categories.optJSONObject(i);
            if (row != null) rows.add(row.optString("name").replace('\u00a0', ' ').trim() + "\t" + row.optDouble("rate")
                    + "\t" + row.optString("allowsDiscounted", "unknown") + "\t" + row.optString("terms")
                    + "\t" + row.optString("capPerReceipt", "none") + "\t" + row.optBoolean("eligibilityUnverified",false));
        }
        Collections.sort(rows);
        return CashbackPeriod.key(period, checked) + ":" + limit + ":" + rows.toString();
    }
    static void show(Activity activity, String store, String period, List<RecommendationEngine.Recommendation> ranked,
                     int limit, int required, Approved approved) {
        if (ranked.isEmpty()) { Toast.makeText(activity, "Нет доступных категорий. Обновите данные.", Toast.LENGTH_LONG).show(); return; }
        String[] labels = new String[ranked.size()]; boolean[] selected = new boolean[ranked.size()];
        for (int i = 0; i < ranked.size(); i++) {
            RecommendationEngine.Recommendation row = ranked.get(i);
            labels[i] = String.format(new Locale("ru", "RU"), "%s · %.0f%%\nПокупки %.2f ₽ · отдельно %s%.2f ₽", row.name, row.rate, row.spend, row.upperBound ? "до " : "≈ ", row.score);
            selected[i] = row.recommended;
        }
        android.widget.TextView title = new android.widget.TextView(activity);
        Runnable updateTitle = () -> {
            boolean uncertain=false;int count=0;
            for(int i=0;i<selected.length;i++)if(selected[i]){count++;uncertain|=ranked.get(i).upperBound;}
            title.setText(store + " — " + period + "\nПроверьте выбор: " + (required == limit ? "ровно " : "до ") + limit + " категорий"
                    + String.format(new Locale("ru","RU"), "\nВыбрано %d · по истории %s%.2f ₽",count,uncertain?"до ":"≈ ",RecommendationEngine.selectedReward(ranked,selected))
                    + (uncertain ? "\nБез проверки всех акционных исключений." : ""));
        };
        updateTitle.run();
        title.setTextSize(18);
        int padding = (int) (20 * activity.getResources().getDisplayMetrics().density + .5f);
        title.setPadding(0, padding, 0, padding / 2);
        title.setTextColor(android.graphics.Color.rgb(15, 44, 88));
        android.widget.LinearLayout content = new android.widget.LinearLayout(activity);
        content.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        android.widget.LinearLayout choices = new android.widget.LinearLayout(activity);
        choices.setOrientation(android.widget.LinearLayout.VERTICAL);
        choices.setPadding(padding, 0, padding, 0);
        scroll.addView(choices);
        choices.addView(title);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            android.widget.CheckBox choice = new android.widget.CheckBox(activity);
            choice.setText(labels[i]);
            choice.setChecked(selected[i]);
            choice.setOnCheckedChangeListener((view, checked) -> {
                selected[index] = checked;
                updateTitle.run();
            });
            choices.addView(choice, new android.widget.LinearLayout.LayoutParams(-1, -2));
        }
        content.addView(scroll, new android.widget.LinearLayout.LayoutParams(-1, 0, 1));
        android.widget.LinearLayout actions = new android.widget.LinearLayout(activity);
        actions.setOrientation(android.widget.LinearLayout.VERTICAL);
        actions.setPadding(padding, 0, padding, padding / 2);
        content.addView(actions, new android.widget.LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(activity).setView(content).create();
        AppUi.button(activity, actions, "Подтвердить выбор", () -> {
            JSONArray names = new JSONArray();
            for (int i = 0; i < selected.length; i++) if (selected[i]) names.put(ranked.get(i).name);
            if (names.length() < required || names.length() > limit) {
                Toast.makeText(activity, required == limit ? "Выберите ровно " + limit + " категорий." : "Выберите от " + required + " до " + limit + " категорий.", Toast.LENGTH_LONG).show();
                return;
            }
            dialog.dismiss();
            approved.accept(names);
        });
        AppUi.button(activity, actions, "Отмена", dialog::dismiss);
        dialog.show();
        int availableHeight = activity.findViewById(android.R.id.content).getHeight();
        if (availableHeight > 0) dialog.getWindow().setLayout(-1, (int) (availableHeight * 0.85));
    }
}
