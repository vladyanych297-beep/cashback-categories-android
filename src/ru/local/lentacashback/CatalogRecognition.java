package ru.local.lentacashback;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

final class CatalogRecognition {
    private CatalogRecognition() {}
    static final class Task {
        volatile boolean cancelled;
        volatile HttpsURLConnection connection;
        void cancel() { cancelled = true; HttpsURLConnection c = connection; if (c != null) c.disconnect(); }
    }
    static int validate(CatalogReports.Batch batch, JSONObject response) throws Exception {
        if (response.getInt("accepted") != batch.products.length() || !batch.chain.equals(response.getString("chain"))
                || response.getInt("inserted") < 0 || response.getInt("inserted") > batch.products.length())
            throw new java.io.IOException("Invalid acknowledgement");
        JSONArray results = response.getJSONArray("results");
        if (results.length() != batch.products.length()) throw new java.io.IOException("Incomplete results");
        int found = 0;
        for (int i = 0; i < results.length(); i++) {
            JSONObject row = results.getJSONObject(i);
            if (!batch.products.getJSONObject(i).getString("name").equals(row.getString("name")))
                throw new java.io.IOException("Wrong product");
            if (!batch.products.getJSONObject(i).optString("product_id").equals(row.optString("product_id")))
                throw new java.io.IOException("Wrong product identity");
            String status = row.getString("status");
            if ("official_exact".equals(status)) found++;
            else if (!"not_found".equals(status) && !"source_unavailable".equals(status) && !"lookup_deferred".equals(status))
                throw new java.io.IOException("Invalid status");
        }
        return found;
    }
    static boolean drain(CatalogReports reports, Task task, int requests) throws Exception {
        boolean unresolved = false, approximate = false;
        for (int request = 0; request < requests && !task.cancelled && reports.enabled(); request++) {
            CatalogReports.Batch batch = reports.batch();
            if (batch.products.length() == 0) return false;
            JSONObject body = new JSONObject().put("chain", batch.chain).put("consent_version", CatalogReports.CONSENT_VERSION)
                    .put("products", batch.products);
            HttpsURLConnection c = (HttpsURLConnection) new URL(CatalogReports.ENDPOINT).openConnection();
            task.connection = c;
            try {
                c.setConnectTimeout(10000); c.setReadTimeout(12000); c.setInstanceFollowRedirects(false);
                c.setRequestMethod("POST"); c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setRequestProperty("X-Cashback-Build", (BuildEdition.TEST ? "test/" : "free/") + BuildEdition.VERSION);
                c.setDoOutput(true);
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8); c.setFixedLengthStreamingMode(payload.length);
                if (task.cancelled || !reports.enabled()) return false;
                reports.notice("Проверяем названия в каталоге магазина…");
                try (java.io.OutputStream out = c.getOutputStream()) { out.write(payload); }
                if (c.getResponseCode() != 200) throw new java.io.IOException("Recognition unavailable");
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (InputStream input = c.getInputStream()) {
                    byte[] buffer = new byte[4096]; int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (bytes.size() + count > 65536 || task.cancelled) throw new java.io.IOException("Interrupted/oversized response");
                        bytes.write(buffer, 0, count);
                    }
                }
                JSONObject response = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                int found = validate(batch, response);
                if (task.cancelled || !reports.enabled()) return false;
                int hints = 0;
                JSONArray answers = response.getJSONArray("results");
                for (int i = 0; i < answers.length(); i++) {
                    JSONObject hint = answers.getJSONObject(i).optJSONObject("suggestion");
                    if (hint != null && "name_rule".equals(hint.optString("basis"))
                            && "approximate".equals(hint.optString("confidence"))) hints++;
                }
                approximate |= hints > 0;
                if (found > 0 || hints > 0) {
                    try (CatalogDictionary catalog = new CatalogDictionary(reports.context)) {
                        if (!catalog.download(batch.chain, true, null)) throw new java.io.IOException("Catalog download unavailable");
                        catalog.saveIdentities(batch, response.getJSONArray("results"));
                    }
                }
                if (task.cancelled || !reports.enabled()) return false;
                reports.acknowledge(batch, response.getJSONArray("results"));
                unresolved |= found + hints < batch.products.length();
                reports.notice((approximate ? "Группы «по названию» приблизительные. " : "")
                        + (unresolved ? "Часть товаров не определена. Сервер повторит проверку по расписанию."
                        : "Найденные категории загружены."));
            } finally { c.disconnect(); task.connection = null; }
        }
        return !task.cancelled && reports.enabled() && reports.batch().products.length() > 0;
    }
}
