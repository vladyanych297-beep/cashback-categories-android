package ru.local.lentacashback;

import android.app.Application;
import android.os.Build;
import android.webkit.WebView;

public final class CashbackApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 28 && getProcessName().equals(getPackageName() + ":perekrestok")) {
            WebView.setDataDirectorySuffix("perekrestok");
        }
    }
}
