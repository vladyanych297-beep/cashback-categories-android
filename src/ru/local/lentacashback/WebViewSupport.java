package ru.local.lentacashback;

import android.content.pm.PackageInfo;
import android.webkit.WebView;

final class WebViewSupport {
    private WebViewSupport() {}
    static String warning() {
        try {
            PackageInfo provider = WebView.getCurrentWebViewPackage();
            if (provider == null || provider.versionName == null) return "";
            int major = Integer.parseInt(provider.versionName.split("\\.")[0]);
            // Chrome 69 from old SDK images cannot parse the current stores' optional chaining.
            if (major > 0 && major < 80) return "На устройстве устарел компонент для открытия сайтов (WebView " + major
                    + "). Обновите Android System WebView или Chrome через магазин приложений. Сохранённые чеки и демонстрация доступны без входа.";
        } catch (RuntimeException unavailable) { /* Keep local history accessible if provider metadata is unavailable. */ }
        return "";
    }
}
