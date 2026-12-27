package ru.local.lentacashback;

import android.app.job.JobParameters;
import android.app.job.JobService;
import javax.net.ssl.HttpsURLConnection;

public final class CatalogDictionaryJob extends JobService {
    private Task current;
    @Override public boolean onStartJob(JobParameters params) {
        current = new Task(params); new Thread(current, "catalog-download").start(); return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        if (current != null) { current.cancelled = true; if (current.connection != null) current.connection.disconnect(); }
        return true;
    }
    final class Task implements Runnable {
        final JobParameters params;
        volatile boolean cancelled;
        volatile HttpsURLConnection connection;
        Task(JobParameters params) { this.params = params; }
        public void run() {
            boolean retry = false;
            try (CatalogDictionary catalog = new CatalogDictionary(CatalogDictionaryJob.this)) {
                for (String chain : CatalogDictionary.CHAINS) {
                    if (cancelled) break;
                    if (!catalog.download(chain, true, this)) retry = true;
                    else android.util.Log.i("CashbackSync", getPackageName() + " refreshed " + chain);
                }
            } catch (RuntimeException error) { retry = true; android.util.Log.w("CatalogDictionary", "Catalog storage unavailable"); }
            finally { if (!cancelled) jobFinished(params, retry); }
        }
    }
}
