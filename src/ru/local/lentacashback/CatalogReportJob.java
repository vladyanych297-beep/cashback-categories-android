package ru.local.lentacashback;

import android.app.job.JobParameters;
import android.app.job.JobService;

public final class CatalogReportJob extends JobService {
    private CatalogRecognition.Task current;
    @Override public boolean onStartJob(JobParameters params) {
        CatalogRecognition.Task task = new CatalogRecognition.Task();
        current = task;
        new Thread(() -> {
            boolean retry = false;
            try (CatalogReports reports = new CatalogReports(this)) {
                retry = CatalogRecognition.drain(reports, task, 10);
            } catch (Exception error) {
                retry = true;
                try (CatalogReports reports = new CatalogReports(this)) {
                    reports.notice("Не удалось завершить поиск. Покупки сохранены; повторим автоматически при доступном интернете.");
                } catch (RuntimeException unavailable) { android.util.Log.w("CatalogReports", "Reporting storage unavailable"); }
            } finally { if (!task.cancelled) jobFinished(params, retry); }
        }, "catalog-report-upload").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        if (current != null) current.cancel();
        return true;
    }
}
