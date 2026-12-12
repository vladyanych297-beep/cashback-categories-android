package ru.local.lentacashback;

import android.app.job.JobParameters;
import android.app.job.JobService;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

public final class CatalogReportJob extends JobService {
    private Task current;
    @Override public boolean onStartJob(JobParameters params) {
        current = new Task(params);
        new Thread(current, "catalog-report-upload").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        if (current != null) current.cancel();
        return true;
    }
    private final class Task implements Runnable {
        final JobParameters params;
        volatile boolean cancelled;
        volatile HttpsURLConnection connection;
        Task(JobParameters params) { this.params = params; }
        void cancel() { cancelled = true; HttpsURLConnection c = connection; if (c != null) c.disconnect(); }
        @Override public void run() {
            boolean retry = false;
            try (CatalogReports reports = new CatalogReports(CatalogReportJob.this)) {
                // Bound one execution; JobScheduler handles further batches and interrupted work.
                for (int request = 0; request < 10 && !cancelled && reports.enabled(); request++) {
                    CatalogReports.Batch batch = reports.batch();
                    if (batch.products.length() == 0) break;
                    JSONObject body = new JSONObject().put("chain", batch.chain)
                            .put("consent_version", CatalogReports.CONSENT_VERSION).put("products", batch.products);
                    HttpsURLConnection c = (HttpsURLConnection) new URL(CatalogReports.ENDPOINT).openConnection();
                    connection = c;
                    try {
                        c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(false);
                        c.setRequestMethod("POST"); c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                        c.setDoOutput(true);
                        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                        c.setFixedLengthStreamingMode(payload.length);
                        if (cancelled || !reports.enabled()) break;
                        try (java.io.OutputStream out = c.getOutputStream()) { out.write(payload); }
                        int code = c.getResponseCode();
                        if (code != 200) {
                            retry = code == 429 || code >= 500;
                            reports.notice(retry ? "Сервер временно недоступен. Названия сохранены, отправка повторится автоматически."
                                    : "Сервер не принял отправку. Названия сохранены; напишите в поддержку.");
                            break;
                        }
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        try (InputStream in = c.getInputStream()) {
                            byte[] buffer = new byte[1024]; int count;
                            while ((count = in.read(buffer)) != -1) {
                                if (bytes.size() + count > 4096) throw new java.io.IOException("Oversized response");
                                bytes.write(buffer, 0, count);
                            }
                        }
                        JSONObject response = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                        int accepted = response.getInt("accepted"), inserted = response.getInt("inserted");
                        if (accepted < 1 || accepted > batch.products.length() || inserted < 0 || inserted > accepted)
                            throw new java.io.IOException("Invalid acknowledgement");
                        if (cancelled || !reports.enabled()) break;
                        reports.acknowledge(batch);
                        retry = true;
                    } finally { c.disconnect(); connection = null; }
                }
                if (!cancelled && reports.enabled() && reports.batch().products.length() == 0) retry = false;
            } catch (Exception error) {
                retry = true;
                try (CatalogReports reports = new CatalogReports(CatalogReportJob.this)) {
                    reports.notice("Не удалось отправить названия. Очередь сохранена; повторим автоматически при доступном интернете.");
                } catch (RuntimeException unavailable) { android.util.Log.w("CatalogReports", "Reporting storage unavailable"); }
            } finally {
                if (!cancelled) jobFinished(params, retry);
            }
        }
    }
}
