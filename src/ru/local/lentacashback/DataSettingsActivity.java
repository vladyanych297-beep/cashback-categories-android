package ru.local.lentacashback;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.LinearLayout;

public final class DataSettingsActivity extends Activity {
    private android.widget.Switch catalogSwitch;
    private android.widget.TextView catalogStatus;
    private android.widget.TextView dictionaryStatus;
    private final android.os.Handler catalogHandler = new android.os.Handler();
    private final Runnable refreshCatalog = new Runnable() {
        @Override public void run() { updateCatalogSetting(); catalogHandler.postDelayed(this, 3000); }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = AppUi.page(this);
        AppUi.text(this, root, "Данные и конфиденциальность", 25);
        AppUi.button(this, root, "Назад", this::finish);
        AppUi.button(this, root, "Инструкция по работе", () -> startActivity(new Intent(this, HelpActivity.class)));
        AppUi.button(this, root, "Политика на сайте", () -> AppUi.openExternal(this, android.net.Uri.parse("https://vladyanych297-beep.github.io/cashback-categories-android/privacy.html")));
        AppUi.button(this, root, "Написать в поддержку", () -> AppUi.openExternal(this,
                android.net.Uri.parse("mailto:" + AppUi.SUPPORT + "?subject=" + android.net.Uri.encode("Кэшбэк - умный выбор — поддержка"))));
        addCatalogSetting(root);
        AppUi.text(this, root, "Удаление очищает историю всех магазинов, категории, настройки отчётов, cookies и входы на сайты внутри приложения. Карты лояльности и аккаунты магазинов сохранятся.", 15);
        AppUi.button(this, root, "Удалить все локальные данные и выйти", () -> new AlertDialog.Builder(this)
                .setTitle("Удалить данные с этого устройства?")
                .setMessage("Чеки, категории и все сессии входа будут удалены. Для нового расчёта потребуется войти и загрузить чеки заново.")
                .setNegativeButton("Отмена", null).setPositiveButton("Удалить данные", (dialog, which) -> clearData()).show());
        AppUi.text(this, root, AppUi.raw(this, "privacy_policy"), 15);
    }
    private void addCatalogSetting(LinearLayout root) {
        AppUi.text(this, root, "Распознавание товаров", 20);
        AppUi.text(this, root, CatalogReports.EXPLANATION, 15);
        catalogSwitch = new android.widget.Switch(this);
        catalogSwitch.setText("Отправлять неизвестные товары");
        catalogSwitch.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
        root.addView(catalogSwitch);
        catalogStatus = AppUi.text(this, root, "", 14);
        AppUi.text(this, root, "Справочники сетей", 20);
        AppUi.text(this, root, "Справочники каждой сети обновляются автоматически при запуске приложения и в фоне при доступном интернете. После обновления чеков справочник проверяется снова. Фоновая проверка — примерно раз в шесть часов; время запуска определяет Android. Товарные группы «по названию» определяет приложение. Новые данные применяются к сохранённым покупкам при открытии отчёта. Загрузка работает и без отправки названий.", 15);
        dictionaryStatus = AppUi.text(this, root, "", 14);
        android.widget.Button retry = new android.widget.Button(this);
        retry.setText("Обновить справочники");
        retry.setAllCaps(false);
        retry.setTextSize(15);
        root.addView(retry, new LinearLayout.LayoutParams(-1, -2));
        retry.setOnClickListener(v -> {
            retry.setEnabled(false);
            retry.setText("Обновляем справочники…");
            CatalogDictionary.refreshAll(this, true, () -> {
                if (isFinishing() || isDestroyed()) return;
                retry.setEnabled(true);
                retry.setText("Обновить справочники");
                updateCatalogSetting();
            });
        });
        updateCatalogSetting();
        catalogSwitch.setOnClickListener(v -> {
            if (catalogSwitch.isChecked()) { catalogSwitch.setChecked(false); CatalogReports.ask(this, this::updateCatalogSetting); }
            else CatalogReports.choose(this, false, this::updateCatalogSetting);
        });
    }
    private void updateCatalogSetting() {
        if (catalogSwitch == null) return;
        try (CatalogReports reports = new CatalogReports(this)) {
            catalogSwitch.setChecked(reports.enabled()); catalogStatus.setText(reports.status());
        } catch (RuntimeException error) { catalogSwitch.setChecked(false); catalogStatus.setText("Настройка отправки недоступна. Закройте и откройте этот раздел."); }
        try (CatalogDictionary catalog = new CatalogDictionary(this)) {
            String[] names = {"Ашан", "Лента", "Магнит", "Перекрёсток", "Пятёрочка"};
            StringBuilder status = new StringBuilder();
            for (int i = 0; i < names.length; i++) status.append(names[i]).append(": ").append(catalog.status(CatalogDictionary.CHAINS[i])).append('\n');
            dictionaryStatus.setText(status);
        } catch (RuntimeException error) { dictionaryStatus.setText("Справочники недоступны. Закройте и откройте этот раздел."); }
    }
    @Override protected void onResume() { super.onResume(); catalogHandler.post(refreshCatalog); }
    @Override protected void onPause() { catalogHandler.removeCallbacks(refreshCatalog); super.onPause(); }

    private void clearData() {
        try (CatalogReports reports = new CatalogReports(this)) { reports.consent(false); }
        catch (RuntimeException error) { showDeletionError(); return; }
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            sendOrderedBroadcast(new Intent(this, PerekrestokDataReset.class), null,
                    new android.content.BroadcastReceiver() {
                        @Override public void onReceive(android.content.Context context, Intent intent) {
                            if (getResultCode() == RESULT_OK) clearMainProfile();
                            else showDeletionError();
                        }
                    }, null, RESULT_CANCELED, null, null);
        } else clearMainProfile();
    }

    private void clearMainProfile() {
        MonthlyReminder.setEnabled(this, false);
        CookieManager.getInstance().removeAllCookies(removed -> {
            try {
                CookieManager.getInstance().flush();
                WebStorage.getInstance().deleteAllData();
                WebView browser = new WebView(this); browser.clearCache(true); browser.clearHistory(); browser.clearFormData(); browser.destroy();
                for (String name : SecurePreferences.STORES) {
                    if (!getSharedPreferences("secure_" + name, MODE_PRIVATE).edit().clear().commit()) throw new IllegalStateException("Storage deletion failed");
                    deleteSharedPreferences("secure_" + name); deleteSharedPreferences(name);
                }
                SecurePreferences.deleteKey();
                if (!getSharedPreferences(StoreSelection.PREFERENCES, MODE_PRIVATE).edit().clear().commit()) throw new IllegalStateException("Settings deletion failed");
                android.widget.Toast.makeText(this, "Локальные данные и сессии входа удалены.", android.widget.Toast.LENGTH_LONG).show();
                startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                finish();
            } catch (Exception error) {
                showDeletionError();
            }
        });
    }

    private void showDeletionError() {
        new AlertDialog.Builder(this).setTitle("Не удалось завершить удаление")
                .setMessage("Повторите удаление или очистите хранилище приложения через настройки Android.")
                .setPositiveButton("Понятно", null).show();
    }
}
