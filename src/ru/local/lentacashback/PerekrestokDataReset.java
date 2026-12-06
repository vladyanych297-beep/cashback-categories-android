package ru.local.lentacashback;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;

public final class PerekrestokDataReset extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        PendingResult result = goAsync();
        CookieManager cookies = CookieManager.getInstance();
        cookies.removeAllCookies(removed -> {
            try {
                cookies.flush();
                WebStorage.getInstance().deleteAllData();
                WebView view = new WebView(context);
                view.clearCache(true);
                view.destroy();
                String name = "secure_" + PerekrestokActivity.STORAGE;
                if (context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()) {
                    result.setResultCode(Activity.RESULT_OK);
                }
            } finally {
                result.finish();
            }
        });
    }
}
