package ru.local.lentacashback;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class AppUi {
    static final String SUPPORT = "esi.company@yandex.ru";
    static int dp(Activity activity, int value) { return (int) (value * activity.getResources().getDisplayMetrics().density + .5f); }
    static int contentWidth(Activity activity) {
        return Math.min(activity.getResources().getDisplayMetrics().widthPixels, dp(activity, 480));
    }
    static void storeActions(Activity activity, LinearLayout root, Runnable back, Runnable overview, Runnable login, Runnable refresh) {
        testBadge(activity, root);
        boolean twoRows=contentWidth(activity)/activity.getResources().getDisplayMetrics().density<380
                || activity.getResources().getConfiguration().fontScale>1.15f;
        String[] names={"Назад","Обзор","Войти","Обновить"};Runnable[] actions={back,overview,login,refresh};
        LinearLayout row=null;
        for(int i=0;i<names.length;i++) {
            if(i==0 || (twoRows && i==2)){row=new LinearLayout(activity);row.setPadding(dp(activity,6),dp(activity,3),dp(activity,6),dp(activity,3));root.addView(row);}
            Button button=new Button(activity);button.setText(names[i]);button.setAllCaps(false);button.setTextSize(14);button.setMinHeight(dp(activity,48));
            final Runnable action=actions[i];button.setOnClickListener(v->action.run());
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);params.setMargins(dp(activity,2),0,dp(activity,2),0);row.addView(button,params);
        }
    }
    static void navigateStore(Activity activity, String phase, boolean leave, Runnable stop, Runnable overview) {
        Runnable target=()->{if(leave)activity.finish();else overview.run();};
        if("IDLE".equals(phase)){target.run();return;}
        if("CHECK_SAVED".equals(phase)) {
            if(!leave){overview.run();return;}
            new android.app.AlertDialog.Builder(activity).setTitle("Сохранение ещё проверяется")
                    .setMessage("Выбор уже отправлен. Если выйти сейчас, результат останется непроверенным. Перед новой попыткой обновите категории на сайте магазина.")
                    .setNegativeButton("Остаться",null).setPositiveButton("Выйти",(d,w)->activity.finish()).show();return;
        }
        new android.app.AlertDialog.Builder(activity).setTitle("Остановить обновление?")
                .setMessage("Проверенные чеки сохранятся. Кнопка «Повторить загрузку» проверит список и продолжит с непрочитанных или изменившихся чеков. Неподтверждённый выбор не отправляется.")
                .setNegativeButton("Продолжить",null).setPositiveButton("Остановить",(d,w)->{stop.run();target.run();}).show();
    }
    static void compactContent(Activity activity, android.view.View content) {
        android.widget.FrameLayout frame = new android.widget.FrameLayout(activity);
        frame.setBackgroundColor(Color.rgb(246, 248, 252));
        frame.addView(content, new android.widget.FrameLayout.LayoutParams(contentWidth(activity), -1, android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL));
        activity.setContentView(frame);
    }
    static void openLogin(Activity activity, android.webkit.WebView web, android.os.Handler handler,
                          String url, java.util.function.BooleanSupplier active) {
        web.loadUrl(url);
        handler.postDelayed(new Runnable() {
            private int attempts;
            @Override public void run() {
                if (activity.isFinishing() || activity.isDestroyed() || !active.getAsBoolean()
                        || web.getVisibility() != android.view.View.VISIBLE || ++attempts > 16) return;
                web.evaluateJavascript(raw(activity, "login_entry"), value -> {
                    if ("\"waiting\"".equals(value) && active.getAsBoolean()) handler.postDelayed(this, 800);
                });
            }
        }, 800);
    }
    static LinearLayout page(Activity activity) {
        activity.getWindow().setStatusBarColor(Color.rgb(15, 68, 135));
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        LinearLayout root = new LinearLayout(activity); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(246, 248, 252));
        root.setPadding(dp(activity, 18), dp(activity, 20), dp(activity, 18), dp(activity, 28));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(dp(activity, 18), dp(activity, 20) + insets.getSystemWindowInsetTop(), dp(activity, 18), dp(activity, 28) + insets.getSystemWindowInsetBottom()); return insets;
        });
        scroll.setBackgroundColor(Color.rgb(246, 248, 252));
        scroll.addView(root, new android.widget.FrameLayout.LayoutParams(contentWidth(activity), -2, android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL));
        activity.setContentView(scroll); testBadge(activity, root); return root;
    }
    private static void testBadge(Activity activity, LinearLayout root) {
        if (!BuildEdition.TEST) return;
        TextView badge=text(activity,root,"ТЕСТ · " + BuildEdition.VERSION,13);
        badge.setTextColor(Color.rgb(163,61,10));
    }
    static TextView text(Activity activity, LinearLayout root, String value, int size) {
        TextView view = new TextView(activity); view.setText(value); view.setTextSize(size); view.setTextColor(Color.rgb(15, 44, 88));
        view.setPadding(0, dp(activity, 8), 0, dp(activity, 8)); root.addView(view); return view;
    }
    static Button button(Activity activity, LinearLayout root, String label, Runnable action) {
        Button button = new Button(activity); button.setText(label); button.setAllCaps(false); button.setTextSize(15);
        button.setOnClickListener(v -> action.run()); root.addView(button, new LinearLayout.LayoutParams(-1, -2)); return button;
    }
    static void openExternal(Activity activity, Uri uri) {
        String scheme = uri.getScheme();
        if (!("https".equalsIgnoreCase(scheme) || "mailto".equalsIgnoreCase(scheme) || "tel".equalsIgnoreCase(scheme))) return;
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)); }
        catch (android.content.ActivityNotFoundException error) { android.widget.Toast.makeText(activity, "Нет приложения для открытия ссылки.", android.widget.Toast.LENGTH_LONG).show(); }
    }
    static String raw(Activity activity, String name) {
        int id = activity.getResources().getIdentifier(name, "raw", activity.getPackageName());
        try (java.io.InputStream stream = activity.getResources().openRawResource(id); java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count; while ((count = stream.read(buffer)) >= 0) out.write(buffer, 0, count);
            return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception error) { throw new IllegalStateException("Не удалось прочитать ресурс приложения", error); }
    }
    static void storageError(Activity activity) {
        LinearLayout root = page(activity);
        text(activity, root, "Защищённые данные недоступны", 24);
        text(activity, root, "Не удалось открыть локальное хранилище. Сохранённые данные не перезаписаны. Откройте настройки приложения, удалите локальные данные и загрузите чеки заново.", 16);
        button(activity, root, "Данные и конфиденциальность", () -> activity.startActivity(new Intent(activity, DataSettingsActivity.class)));
        button(activity, root, "Назад", activity::finish);
    }
}
