package ru.local.lentacashback;

import android.app.Activity;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import ru.rustore.sdk.appupdate.listener.InstallStateUpdateListener;
import ru.rustore.sdk.appupdate.manager.RuStoreAppUpdateManager;
import ru.rustore.sdk.appupdate.manager.factory.RuStoreAppUpdateManagerFactory;
import ru.rustore.sdk.appupdate.model.AppUpdateInfo;
import ru.rustore.sdk.appupdate.model.AppUpdateOptions;
import ru.rustore.sdk.appupdate.model.AppUpdateType;
import ru.rustore.sdk.appupdate.model.InstallStatus;
import ru.rustore.sdk.appupdate.model.UpdateAvailability;

final class RuStoreUpdates {
    private static final String TAG = "RuStoreUpdates";
    private static final AppUpdateOptions FLEXIBLE = new AppUpdateOptions.Builder()
            .appUpdateType(AppUpdateType.FLEXIBLE).build();

    private final Activity activity;
    private final LinearLayout panel;
    private final RuStoreAppUpdateManager manager;
    private final InstallStateUpdateListener listener = state -> showInstallState(state.getInstallStatus());
    private boolean closed;
    private boolean checking;
    private boolean starting;
    private boolean deferred;

    RuStoreUpdates(Activity activity, LinearLayout panel) {
        this.activity = activity;
        this.panel = panel;
        manager = RuStoreAppUpdateManagerFactory.INSTANCE.create(activity.getApplicationContext());
        manager.registerListener(listener);
    }

    void check() {
        if (checking || starting) return;
        checking = true;
        manager.getAppUpdateInfo()
                .addOnSuccessListener(info -> activity.runOnUiThread(() -> {
                    checking = false;
                    if (!closed) render(info);
                }))
                .addOnFailureListener(error -> activity.runOnUiThread(() -> {
                    checking = false;
                    Log.d(TAG, "Update check unavailable", error);
                }));
    }

    private void render(AppUpdateInfo info) {
        int status = info.getInstallStatus();
        if (status == InstallStatus.DOWNLOADED || status == InstallStatus.DOWNLOADING
                || status == InstallStatus.PENDING) {
            renderStatus(status);
        } else if (!deferred && info.getUpdateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
            showAction("В RuStore доступна новая версия", "Обновить", () -> download(info));
        } else {
            hide();
        }
    }

    private void download(AppUpdateInfo info) {
        starting = true;
        showMessage("Открываем обновление в RuStore…");
        manager.startUpdateFlow(info, FLEXIBLE)
                .addOnSuccessListener(result -> activity.runOnUiThread(() -> {
                    starting = false;
                    if (closed) return;
                    if (result == Activity.RESULT_OK) {
                        check();
                    } else {
                        deferred = true;
                        hide();
                    }
                }))
                .addOnFailureListener(this::showError);
    }

    private void showInstallState(int status) {
        activity.runOnUiThread(() -> {
            if (!closed) renderStatus(status);
        });
    }

    private void renderStatus(int status) {
        if (deferred) {
            hide();
        } else if (status == InstallStatus.DOWNLOADED) {
            showAction("Обновление скачано", "Установить", () -> {
                showMessage("RuStore устанавливает обновление…");
                manager.completeUpdate(FLEXIBLE).addOnFailureListener(this::showError);
            });
        } else if (status == InstallStatus.DOWNLOADING || status == InstallStatus.PENDING) {
            showMessage("RuStore скачивает обновление…");
        }
    }

    private void showMessage(String message) {
        panel.removeAllViews();
        TextView text = new TextView(activity);
        text.setText(message);
        text.setTextSize(15);
        panel.addView(text);
        panel.setVisibility(View.VISIBLE);
    }

    private void showAction(String message, String label, Runnable action) {
        showMessage(message);
        AppUi.button(activity, panel, label, action);
        AppUi.button(activity, panel, "Позже", () -> {
            deferred = true;
            hide();
        });
    }

    private void hide() {
        panel.removeAllViews();
        panel.setVisibility(View.GONE);
    }

    private void showError(Throwable error) {
        activity.runOnUiThread(() -> {
            starting = false;
            if (closed) return;
            Log.w(TAG, "Could not update using RuStore", error);
            Toast.makeText(activity, "Не удалось обновиться через RuStore. Попробуйте позже.",
                    Toast.LENGTH_LONG).show();
            showAction("Обновление RuStore", "Повторить проверку", this::check);
        });
    }

    void close() {
        closed = true;
        manager.unregisterListener(listener);
    }
}
