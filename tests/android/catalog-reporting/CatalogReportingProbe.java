package ru.local.lentacashback;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import org.json.JSONArray;
import org.json.JSONObject;

public final class CatalogReportingProbe extends Activity {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private void result(String text) {
        android.widget.TextView view = new android.widget.TextView(this); view.setText(text); view.setTextSize(20); setContentView(view);
        android.util.Log.i("CatalogProbe", text);
    }
    static JSONArray receipts(String name) throws Exception {
        return new JSONArray().put(new JSONObject().put("date", "2026-12-12").put("id", "PRIVATE-RECEIPT")
                .put("phone", "+79001234567").put("items", new JSONArray().put(new JSONObject()
                .put("name", name).put("paid", 145.67).put("account", "PRIVATE-ACCOUNT"))));
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try (CatalogReports reports = new CatalogReports(this)) {
            String phase = getIntent().getStringExtra("phase");
            if ("read".equals(phase)) {
                check(reports.enabled(), "consent survives process death");
                check(reports.batch().products.length() > 0, "queue survives process death");
                check(!reports.status().contains("PRIVATE"), "status does not expose receipt fields");
                reports.consent(false);
                check(!reports.enabled() && reports.batch().products.length() == 0, "disable clears pending names");
                result("CATALOG_PERSISTENCE_AND_DISABLE_PASS"); return;
            }
            reports.consent(false);
            reports.enqueue("lenta", receipts("Синтетический товар QA"));
            check(reports.batch().products.length() == 0, "no queue before consent");
            reports.consent(true);
            reports.enqueue("magnit", receipts("Молоко 3%"));
            check(reports.batch().products.length() == 0, "known Magnit merchandise excluded");
            String[] chains = {"magnit"};
            for (String chain : chains) {
                reports.enqueue(chain, receipts("Синтетический товар QA"));
                reports.enqueue(chain, receipts("Синтетический товар QA"));
            }
            try (android.database.Cursor c = reports.getReadableDatabase().rawQuery("SELECT COUNT(*),COUNT(DISTINCT chain) FROM queue", null)) {
                c.moveToFirst(); check(c.getInt(0) == 1 && c.getInt(1) == 1, "deduplication of available chain");
            }
            try (android.database.Cursor c = reports.getReadableDatabase().rawQuery("SELECT payload FROM queue", null)) {
                while (c.moveToNext()) check(c.getString(0).startsWith("v1:") && !c.getString(0).contains("Синтетический"), "encrypted queue");
            }
            CatalogReports.Batch batch = reports.batch();
            JSONObject product = batch.products.getJSONObject(0);
            check(product.length() == 1 && product.has("name"), "network allowlist excludes receipt data");
            reports.acknowledge(batch);
            reports.enqueue(batch.chain, receipts("Синтетический товар QA"));
            try (android.database.Cursor c = reports.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM queue WHERE sent=0", null)) {
                c.moveToFirst(); check(c.getInt(0) == 0, "acknowledged observation is not requeued");
            }
            reports.enqueue("magnit", receipts("Второй синтетический товар QA"));
            result("CATALOG_QUEUE_AND_PRIVACY_PASS");
        } catch (Throwable failure) { result("CATALOG_FAIL " + failure.getClass().getSimpleName() + ": " + failure.getMessage()); }
    }
}
