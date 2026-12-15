package ru.local.lentacashback;

import android.app.Activity;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.LocalDate;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public final class CatalogAutoProbe extends Activity {
    private void check(boolean value, String name) { if (!value) throw new AssertionError(name); }
    private void result(String text) {
        android.util.Log.i("CatalogAutoProbe", text);
        TextView view = new TextView(this); view.setText(text); setContentView(view);
    }
    private void fail(Throwable error) { result("AUTO_FAIL " + error.getClass().getSimpleName() + ": " + error.getMessage()); }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            String phase = getIntent().getStringExtra("phase");
            if ("schedule".equals(phase)) {
                JobScheduler scheduler = getSystemService(JobScheduler.class);
                scheduler.cancel(CatalogDictionary.JOB_ID);
                scheduler.schedule(new JobInfo.Builder(CatalogDictionary.JOB_ID, new ComponentName(this, CatalogDictionaryJob.class))
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(24 * 3600000L).build());
                CatalogDictionary.schedule(this);
                JobInfo job = scheduler.getPendingJob(CatalogDictionary.JOB_ID);
                check(job.getIntervalMillis() == 6 * 3600000L, "old daily job migrates to six hours");
                check(job.isPersisted() && job.getNetworkType() == JobInfo.NETWORK_TYPE_ANY, "network and restart constraints");
                check(job.getInitialBackoffMillis() == 60000L, "retry waits for database cooldown");
                CatalogDictionary.schedule(this);
                check(scheduler.getAllPendingJobs().size() == 1, "no duplicate periodic jobs");
                result("AUTO_SCHEDULE_PASS");
            } else if ("download".equals(phase)) {
                deleteDatabase("catalog-dictionary.sqlite3"); // Isolated fixture storage only.
                CatalogDictionary.class.getDeclaredMethod("refreshAll", Context.class, boolean.class, Runnable.class)
                        .invoke(null, this, false, (Runnable) () -> {
                    try (CatalogDictionary catalog = new CatalogDictionary(this)) {
                        for (String chain : CatalogDictionary.CHAINS) {
                            check(!catalog.revision(chain).isEmpty(), "automatic download " + chain);
                            check(catalog.rules(chain).size() > 0, "loaded rules " + chain);
                        }
                        check(catalog.products("magnit").size() > 8000, "official Magnit snapshot");
                        result("AUTO_FIVE_DOWNLOAD_PASS");
                    } catch (Throwable error) { fail(error); }
                });
            } else if ("view".equals(phase)) showReport();
            else throw new IllegalArgumentException("Unknown phase");
        } catch (Throwable error) { fail(error); }
    }
    private String text(android.view.View view) {
        StringBuilder all = new StringBuilder();
        if (view instanceof TextView) all.append(((TextView) view).getText()).append('\n');
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) all.append(text(group.getChildAt(i)));
        }
        return all.toString();
    }
    private void showReport() throws Exception {
        String name, category;
        try (CatalogDictionary catalog = new CatalogDictionary(this)) {
            Map.Entry<String, String> unknown = null;
            for (Map.Entry<String, String> row : catalog.products("magnit").entrySet()) {
                if ("Категория товара не определена".equals(MagnitProductCategories.category(row.getKey()))) { unknown = row; break; }
            }
            check(unknown != null, "official snapshot contains a product without a bundled rule");
            name = unknown.getKey(); category = unknown.getValue();
            JSONObject empty = new JSONObject().put("schema", 1).put("chain", "magnit")
                    .put("revision", new String(new char[64]).replace('\0', 'b')).put("products", new JSONArray()).put("rules", new JSONArray());
            catalog.replace("magnit", empty);
            catalog.getWritableDatabase().execSQL("UPDATE versions SET next_attempt=? WHERE chain='magnit'", new Object[]{System.currentTimeMillis() + 6 * 3600000L});
        }
        final String expected = category;
        JSONObject snapshot = new JSONObject().put("schema", 1).put("chain", "magnit")
                .put("revision", new String(new char[64]).replace('\0', 'a'))
                .put("rules", new JSONArray()).put("products", new JSONArray().put(new JSONObject().put("name", name)
                        .put("category", new JSONArray(java.util.Arrays.asList(category.split(" › ")))).put("source_url", "https://magnit.ru/")));
        LocalDate today = LocalDate.now();
        android.content.SharedPreferences prefs = getSharedPreferences("fixture-report", MODE_PRIVATE);
        String selectedStart = today.minusDays(1).toString();
        prefs.edit().putString("purchase_report_start", selectedStart).putString("purchase_report_end", today.toString()).commit();
        JSONArray receipts = new JSONArray().put(new JSONObject().put("url", "fixture-only:1").put("date", today.toString()).put("paid", 12.34)
                .put("items", new JSONArray().put(new JSONObject().put("name", name).put("paid", 12.34))));
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); scroll.addView(root); setContentView(scroll);
        PurchaseStatisticsView.append(this, root, receipts, new JSONArray(), prefs, today.minusDays(3), today, "magnit");
        root.postDelayed(() -> {
            try {
                check(text(root).contains("Категория товара не определена"), "unknown before new snapshot");
                startActivity(new Intent(this, Writer.class).putExtra("snapshot", snapshot.toString()));
            } catch (Throwable error) { fail(error); }
        }, 2000);
        root.postDelayed(() -> {
            try {
                check(text(root).contains(expected), "open report sees snapshot from another process");
                check(!text(root).contains("Категория товара не определена"), "unknown regrouped automatically");
                check(text(root).contains("12,34"), "amount preserved");
                check(selectedStart.equals(prefs.getString("purchase_report_start", "")), "date selection preserved");
                TextView pass = new TextView(this); pass.setText("AUTO_REPORT_RECALC_PASS"); root.addView(pass);
                android.util.Log.i("CatalogAutoProbe", "AUTO_REPORT_RECALC_PASS");
            } catch (Throwable error) { fail(error); }
        }, 7000);
    }
    public static final class Writer extends Activity {
        @Override public void onCreate(Bundle state) {
            super.onCreate(state);
            try (CatalogDictionary catalog = new CatalogDictionary(this)) {
                catalog.replace("magnit", new JSONObject(getIntent().getStringExtra("snapshot")));
            } catch (Exception error) { throw new IllegalStateException("Fixture write failed", error); }
            finish();
        }
    }
}
