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
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = AppUi.page(this);
        AppUi.text(this, root, "Данные и конфиденциальность", 25);
        AppUi.button(this, root, "Назад", this::finish);
        AppUi.button(this, root, "Инструкция по работе", () -> startActivity(new Intent(this, HelpActivity.class)));
        AppUi.button(this, root, "Политика на сайте", () -> AppUi.openExternal(this, android.net.Uri.parse("https://vladyanych297-beep.github.io/cashback-categories-android/privacy.html")));
        AppUi.button(this, root, "Написать в поддержку", () -> AppUi.openExternal(this,
                android.net.Uri.parse("mailto:" + AppUi.SUPPORT + "?subject=" + android.net.Uri.encode("Кэшбэк - умный выбор — поддержка"))));
        AppUi.text(this, root, "Удаление очищает историю всех магазинов, категории, настройки отчётов, cookies и входы на сайты внутри приложения. Карты лояльности и аккаунты магазинов сохранятся.", 15);
        AppUi.button(this, root, "Удалить все локальные данные и выйти", () -> new AlertDialog.Builder(this)
                .setTitle("Удалить данные с этого устройства?")
                .setMessage("Чеки, категории и все сессии входа будут удалены. Для нового расчёта потребуется войти и загрузить чеки заново.")
                .setNegativeButton("Отмена", null).setPositiveButton("Удалить данные", (dialog, which) -> clearData()).show());
        AppUi.text(this, root, AppUi.raw(this, "privacy_policy"), 15);
    }
    private void clearData() {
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
