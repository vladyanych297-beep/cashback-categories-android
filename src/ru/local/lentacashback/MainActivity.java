package ru.local.lentacashback;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private static final int REMINDER_PERMISSION = 510;
    private static final Uri PROJECT_COMMUNITY = Uri.parse("https://vk.ru/club244043208");
    private android.widget.Switch reminderSwitch;
    private RuStoreUpdates updates;
    private Button previewReminder;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.rgb(15, 68, 135));
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(28));
        root.setBackgroundColor(Color.rgb(246, 248, 252));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(dp(18), dp(20) + insets.getSystemWindowInsetTop(), dp(18), dp(28) + insets.getSystemWindowInsetBottom());
            return insets;
        });
        scroll.setBackgroundColor(Color.rgb(246, 248, 252));
        scroll.addView(root, new android.widget.FrameLayout.LayoutParams(AppUi.contentWidth(this), -2, android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL));
        setContentView(scroll);
        addText(root, BuildEdition.TITLE, 27, Color.rgb(15, 44, 88));
        addText(root, "Выбирайте выгодные категории в магазинах по истории покупок.", 15, Color.rgb(70, 78, 91));
        Button support = AppUi.button(this, root, "Поддержать проект", this::showProjectSupport);
        support.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(15, 68, 135)));
        support.setTextColor(Color.WHITE);
        support.setMinHeight(dp(48));
        addText(root, BuildEdition.EDITION, 13, BuildEdition.TEST ? Color.rgb(163, 61, 10) : Color.rgb(15, 68, 135));
        if (BuildEdition.TEST) addText(root, "Магазины работают с реальными аккаунтами. Категории сохраняются только после вашего подтверждения.", 13, Color.rgb(163, 61, 10));
        String browserWarning = WebViewSupport.warning();
        if (!browserWarning.isEmpty()) addText(root, browserWarning, 14, Color.rgb(126, 74, 0));
        AppUi.button(this, root, "Инструкция по работе", () -> startActivity(new Intent(this, HelpActivity.class)));
        LinearLayout stores = new LinearLayout(this);
        stores.setOrientation(LinearLayout.VERTICAL);
        StoreSelection.addButton(this, root, () -> renderStores(stores));
        root.addView(stores, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
        renderStores(stores);
        addReminderSetting(root);
        AppUi.button(this, root, "Посмотреть демонстрацию", () -> startActivity(new Intent(this, DemoActivity.class)));
        AppUi.button(this, root, "Данные и конфиденциальность", () -> startActivity(new Intent(this, DataSettingsActivity.class)));
        addText(root, BuildEdition.VERSION + (BuildEdition.TEST ? " · тест · " + BuildEdition.BUILD_ID : "") + " · Поддержка: " + AppUi.SUPPORT, 12, Color.rgb(100, 105, 115));
        addText(root, "Неофициальное приложение. Не связано с торговыми сетями.", 12, Color.rgb(100, 105, 115));
        addText(root, "© 2026 ESI.Company", 12, Color.rgb(100, 105, 115));
        CatalogReports.promptOnce(this);
        CatalogDictionary.schedule(this);
        if (!BuildEdition.TEST) {
            LinearLayout updatePanel = new LinearLayout(this);
            updatePanel.setOrientation(LinearLayout.VERTICAL);
            updatePanel.setVisibility(android.view.View.GONE);
            root.addView(updatePanel, 2);
            updates = new RuStoreUpdates(this, updatePanel);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        CatalogDictionary.refreshAll(this, true, null);
        if (updates != null) updates.check();
    }

    @Override protected void onDestroy() {
        if (updates != null) updates.close();
        super.onDestroy();
    }

    private void showProjectSupport() {
        new AlertDialog.Builder(this)
                .setTitle("Поддержать проект")
                .setMessage("В сообществе проекта ВКонтакте есть закреплённый пост для разовой поддержки. Все функции приложения доступны бесплатно.")
                .setPositiveButton("Открыть сообщество ВКонтакте", (dialog, which) -> AppUi.openExternal(this, PROJECT_COMMUNITY))
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private void addReminderSetting(LinearLayout root) {
        reminderSwitch = new android.widget.Switch(this);
        reminderSwitch.setText("Напоминать 1-го числа");
        reminderSwitch.setMinHeight(dp(48));
        reminderSwitch.setChecked(MonthlyReminder.enabled(this));
        reminderSwitch.setOnClickListener(view -> {
            boolean enabled = reminderSwitch.isChecked();
            if (enabled && android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                reminderSwitch.setChecked(false);
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REMINDER_PERMISSION);
                return;
            }
            MonthlyReminder.setEnabled(this, enabled);
            previewReminder.setVisibility(enabled ? android.view.View.VISIBLE : android.view.View.GONE);
        });
        root.addView(reminderSwitch);
        previewReminder = AppUi.button(this, root, "Проверить уведомление", () -> {
            MonthlyReminder.preview(this);
            android.widget.Toast.makeText(this,"Пробное уведомление придёт примерно через 10 секунд",android.widget.Toast.LENGTH_SHORT).show();
        });
        previewReminder.setVisibility(reminderSwitch.isChecked() ? android.view.View.VISIBLE : android.view.View.GONE);
        addText(root, "Около 10:00 по местному времени. Уведомление откроет список магазинов.", 13, Color.rgb(70, 78, 91));
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REMINDER_PERMISSION && reminderSwitch != null
                && results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            MonthlyReminder.setEnabled(this, true);
            reminderSwitch.setChecked(true);
            previewReminder.setVisibility(android.view.View.VISIBLE);
        }
    }

    private void renderStores(LinearLayout stores) {
        stores.removeAllViews();
        if (StoreSelection.enabled(this, "auchan")) addStore(stores, "Ашан", "Чеки и категории Ашана", Color.rgb(0, 143, 85), AuchanActivity.class);
        if (StoreSelection.enabled(this, "lenta")) addStore(stores, "Лента", "Чеки и категории Ленты", Color.rgb(0, 78, 170), LentaActivity.class);
        if (StoreSelection.enabled(this, "magnit")) addStore(stores, "Магнит", "История операций и категории Магнит Плюс", Color.rgb(218, 31, 38), MagnitActivity.class);
        if (StoreSelection.enabled(this, "perekrestok")) addStore(stores, "Перекрёсток", "Чеки и категории кэшбэка X5 Клуба", Color.rgb(0, 117, 77), PerekrestokActivity.class);
        if (StoreSelection.enabled(this, "pyaterochka")) addStore(stores, "Пятёрочка", "Чеки и категории кэшбэка X5 Клуба", Color.rgb(22, 145, 72), PyaterochkaActivity.class);
        if (stores.getChildCount() == 0) addText(stores, "Магазины не выбраны. Нажмите «Выбрать магазины», чтобы добавить нужные.", 15, Color.rgb(70, 78, 91));
    }

    private void addStore(LinearLayout root, String title, String subtitle, int color, Class<?> target) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(14), dp(18), dp(14));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(2), color);
        card.setBackground(bg);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(0, dp(12), 0, 0);
        root.addView(card, cardParams);
        addText(card, title, 22, color);
        addText(card, subtitle, 14, Color.rgb(68, 76, 88));
        Button open = new Button(this);
        open.setText("Открыть");
        open.setAllCaps(false);
        open.setTextSize(15);
        open.setOnClickListener(v -> startActivity(new Intent(this, target)));
        open.setMinHeight(dp(52));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(8), 0, 0);
        card.addView(open, p);
    }

    private TextView addText(LinearLayout root, String text, int size, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, dp(6), 0, dp(4));
        root.addView(view, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
        return view;
    }

    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }
}
