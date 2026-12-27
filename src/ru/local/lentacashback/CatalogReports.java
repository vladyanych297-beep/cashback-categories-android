package ru.local.lentacashback;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

final class CatalogReports extends SQLiteOpenHelper {
    static final int JOB_ID = 8121;
    static final int CONSENT_VERSION = 4;
    static final String ENDPOINT = "https://94.180.57.229/v1/recognize-products";
    static final String EXPLANATION = "После согласия приложение отправляет разработчику по HTTPS код сети, названия товаров и доступные артикулы магазина, для которых нет точного совпадения в справочнике. Сервер проверяет свой справочник и выполняет поиск в доступных официальных каталогах соответствующего магазина. Названия товаров и артикулы передаются также этому магазину. Для суточной статистики передаются тип сборки и версия приложения без идентификатора устройства. Суммы, даты, номера чеков, телефон и данные входа не передаются.\n\nСправочники Ашана, Ленты, Магнита, Перекрёстка и Пятёрочки хранятся отдельно. Найденные категории загружаются в приложение во время обработки покупок. Если точного совпадения нет или каталог недоступен, сохраняются исходные покупки и прежний результат. Товарная категория сама по себе не подтверждает участие товара в акции кэшбэка.\n\nБез интернета названия хранятся в зашифрованной очереди. Отправку можно отключить в разделе «Данные и конфиденциальность»; очередь будет удалена. Уже переданные названия останутся на сервере без привязки к вашему аккаунту.";
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    final Context context;
    private final SecurePreferences codec;

    CatalogReports(Context context) {
        super(context.getApplicationContext(), "catalog-reports.sqlite3", null, 1);
        this.context = context.getApplicationContext();
        codec = (SecurePreferences) SecurePreferences.open(this.context, "catalog_reports_v1");
        setWriteAheadLoggingEnabled(true);
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE settings(id INTEGER PRIMARY KEY,consent INTEGER NOT NULL DEFAULT 0,prompted INTEGER NOT NULL DEFAULT 0,notice TEXT NOT NULL DEFAULT '',last_sent INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("INSERT INTO settings(id) VALUES(1)");
        db.execSQL("CREATE TABLE queue(key TEXT PRIMARY KEY,chain TEXT NOT NULL,payload TEXT,sent INTEGER NOT NULL DEFAULT 0,created INTEGER NOT NULL)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { throw new IllegalStateException("Unsupported reporting schema"); }
    boolean enabled() { return number("consent") == CONSENT_VERSION; }
    boolean prompted() { return number("prompted") >= CONSENT_VERSION || (number("prompted") != 0 && number("consent") == 0); }
    private long number(String column) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT " + column + " FROM settings WHERE id=1", null)) { c.moveToFirst(); return c.getLong(0); }
    }
    void consent(boolean enabled) {
        SQLiteDatabase db = getWritableDatabase(); db.beginTransaction();
        try {
            db.execSQL("UPDATE settings SET consent=?,prompted=?,notice='' WHERE id=1", new Object[]{enabled ? CONSENT_VERSION : 0, CONSENT_VERSION});
            if (!enabled) db.delete("queue", null, null);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        if (!enabled) context.getSystemService(JobScheduler.class).cancel(JOB_ID);
    }
    void notice(String text) { ContentValues v = new ContentValues(); v.put("notice", text); getWritableDatabase().update("settings", v, "id=1", null); }
    String status() {
        if (!enabled()) return "Отправка выключена.";
        long pending;
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM queue WHERE sent=0", null)) { c.moveToFirst(); pending = c.getLong(0); }
        String message;
        try (Cursor c = getReadableDatabase().rawQuery("SELECT notice FROM settings WHERE id=1", null)) { c.moveToFirst(); message = c.getString(0); }
        return (pending > 0 ? "Ожидают отправки: " + pending + ". " : number("last_sent") > 0 ? "Очередь отправлена. " : "Новых названий для отправки пока нет. ") + message;
    }
    void enqueue(String chain, JSONArray receipts) throws Exception {
        if (!CatalogProduct.chain(chain)) throw new IllegalArgumentException("Unknown retailer");
        Map<String, String> known, identities;
        try (CatalogDictionary catalog = new CatalogDictionary(context)) { known = catalog.products(chain); identities = catalog.identityNames(chain); }
        SQLiteDatabase db = getWritableDatabase(); db.beginTransaction();
        try {
            if (!enabled()) { db.setTransactionSuccessful(); return; }
            db.delete("queue", "sent=1 AND created<?", new String[]{Long.toString(System.currentTimeMillis() - 180L * 86400000L)});
            int pending;
            try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM queue WHERE sent=0", null)) { c.moveToFirst(); pending = c.getInt(0); }
            for (int r = 0; r < receipts.length(); r++) {
                JSONObject receipt = receipts.optJSONObject(r);
                JSONArray items = receipt == null ? null : receipt.optJSONArray("items");
                if (items == null) continue;
                for (int p = 0; p < items.length(); p++) {
                    JSONObject item = items.optJSONObject(p); if (item == null || !(item.opt("name") instanceof String)) continue;
                    String name = CatalogProduct.unknownName(chain, item.optString("name"));
                    String id = CatalogProduct.productId(chain, item.optString("productId"));
                    if (!id.isEmpty() && "Товар без названия".equals(item.optString("name"))) name = "Товар без названия";
                    if (name.isEmpty() || (id.isEmpty() ? known.containsKey(CatalogMerchandise.key(name)) : identities.containsKey(id))) continue;
                    String key = CatalogProduct.key(chain, name, id);
                    try (Cursor exists = db.rawQuery("SELECT sent FROM queue WHERE key=?", new String[]{key})) { if (exists.moveToFirst() && exists.getInt(0) == 0) continue; }
                    if (pending >= 10000) { notice("Очередь заполнена. Остальные названия проверим при следующем обновлении истории."); break; }
                    ContentValues row = new ContentValues(); row.put("key", key); row.put("chain", chain);
                    JSONObject product = new JSONObject().put("name", name);
                    if (!id.isEmpty()) product.put("product_id", id);
                    row.put("payload", codec.seal(key, product.toString()));
                    row.put("created", System.currentTimeMillis()); row.put("sent", 0);
                    if (db.insertWithOnConflict("queue", null, row, SQLiteDatabase.CONFLICT_REPLACE) != -1) pending++;
                }
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    static final class Batch {
        String chain;
        final JSONArray products = new JSONArray();
        final java.util.List<String> keys = new java.util.ArrayList<>();
    }
    Batch batch() throws Exception {
        Batch batch = new Batch();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT chain FROM queue WHERE sent=0 ORDER BY created,key LIMIT 1", null)) {
            if (!c.moveToFirst()) return batch; batch.chain = c.getString(0);
        }
        try (Cursor c = getReadableDatabase().rawQuery("SELECT key,payload FROM queue WHERE sent=0 AND chain=? ORDER BY created,key LIMIT 10", new String[]{batch.chain})) {
            while (c.moveToNext()) { batch.keys.add(c.getString(0)); batch.products.put(new JSONObject((String) codec.unseal(c.getString(0), c.getString(1)))); }
        }
        return batch;
    }
    void acknowledge(Batch batch) {
        SQLiteDatabase db = getWritableDatabase(); db.beginTransaction();
        try {
            ContentValues row = new ContentValues(); row.putNull("payload"); row.put("sent", 1);
            for (String key : batch.keys) db.update("queue", row, "key=?", new String[]{key});
            db.execSQL("UPDATE settings SET last_sent=?,notice='' WHERE id=1", new Object[]{System.currentTimeMillis()});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    void acknowledge(Batch batch, JSONArray results) throws Exception {
        Batch completed = new Batch();
        SQLiteDatabase db = getWritableDatabase(); db.beginTransaction();
        try {
            for (int i = 0; i < results.length(); i++) {
                String key = batch.keys.get(i);
                if ("lookup_deferred".equals(results.getJSONObject(i).getString("status"))) {
                    ContentValues later = new ContentValues(); later.put("created", System.currentTimeMillis());
                    db.update("queue", later, "key=? AND sent=0", new String[]{key});
                } else completed.keys.add(key);
            }
            acknowledge(completed);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    void schedule() {
        if (!enabled()) return;
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM queue WHERE sent=0 LIMIT 1", null)) { if (!c.moveToFirst()) return; }
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(JOB_ID) == null) {
            int result = scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, CatalogReportJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                    .setBackoffCriteria(30000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
            if (result != JobScheduler.RESULT_SUCCESS) notice("Android отложил отправку. Повторим при следующем открытии магазина.");
        }
    }
    static void offer(Context context, String chain, JSONArray receipts) { offer(context, chain, receipts, null); }
    static void offer(Context context, String chain, JSONArray receipts, Runnable finished) {
        Context app = context.getApplicationContext();
        WORK.execute(() -> {
            try {
                try (CatalogDictionary catalog = new CatalogDictionary(app)) { catalog.download(chain, true, null); }
                catch (RuntimeException error) { android.util.Log.w("CatalogDictionary", "Catalog storage unavailable"); }
                try (CatalogReports reports = new CatalogReports(app)) {
                    reports.enqueue(chain, receipts);
                    try { CatalogRecognition.drain(reports, new CatalogRecognition.Task(), 10); }
                    finally { reports.schedule(); }
                }
                catch (Exception error) { recordFailure(app); }
            } finally {
                if (finished != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(finished);
            }
        });
    }
    static void recordFailure(Context context) {
        try (CatalogReports reports = new CatalogReports(context)) { reports.notice("Не удалось подготовить отправку. Обновите историю магазина; если сообщение повторится, напишите в поддержку."); }
        catch (RuntimeException unavailable) { android.util.Log.w("CatalogReports", "Reporting storage unavailable"); }
    }
    static void offerSaved(Context context) {
        Context app = context.getApplicationContext();
        WORK.execute(() -> {
            try (CatalogReports reports = new CatalogReports(app)) {
                if (!reports.enabled()) return;
                String[][] stores = {{"lenta", "MainActivity", "local_history_v1_receipts"}, {"magnit", "store_magnit_v1", "receipts"},
                    {"auchan", "store_auchan_v1", "receipts"}, {"perekrestok", "store_perekrestok_v1", "receipts"},
                    {"pyaterochka", "store_pyaterochka_v1", "receipts"}};
                for (String[] store : stores) {
                    try { reports.enqueue(store[0], new JSONArray(SecurePreferences.open(app, store[1]).getString(store[2], "[]"))); }
                    catch (Exception error) { reports.notice("Часть истории недоступна для отправки. Обновите соответствующий магазин."); }
                }
                try { CatalogRecognition.drain(reports, new CatalogRecognition.Task(), 10); }
                catch (Exception error) { reports.notice("Не удалось завершить поиск. Покупки сохранены; повторим автоматически."); }
                finally { reports.schedule(); }
            } catch (RuntimeException error) { recordFailure(app); }
        });
    }
    static void choose(android.app.Activity activity, boolean enabled, Runnable changed) {
        try (CatalogReports reports = new CatalogReports(activity)) { reports.consent(enabled); }
        catch (RuntimeException error) { new android.app.AlertDialog.Builder(activity).setTitle("Настройка не сохранена")
                .setMessage("Не удалось изменить настройку отправки. Откройте этот раздел ещё раз; если ошибка повторится, напишите в поддержку.")
                .setPositiveButton("Понятно", null).show(); changed.run(); return; }
        if (enabled) offerSaved(activity);
        changed.run();
    }
    static void ask(android.app.Activity activity, Runnable changed) {
        android.widget.TextView message = new android.widget.TextView(activity);
        message.setText(EXPLANATION); message.setTextSize(16);
        int padding = (int) (24 * activity.getResources().getDisplayMetrics().density);
        message.setPadding(padding, padding / 2, padding, padding / 2);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity); scroll.addView(message);
        android.widget.LinearLayout content = new android.widget.LinearLayout(activity);
        int height = Math.min((int) (360 * activity.getResources().getDisplayMetrics().density),
                activity.getResources().getDisplayMetrics().heightPixels / 2);
        content.addView(scroll, new android.widget.LinearLayout.LayoutParams(-1, height));
        new android.app.AlertDialog.Builder(activity).setTitle("Помочь распознавать товары?").setView(content)
                .setPositiveButton("Разрешить", (d, w) -> choose(activity, true, changed))
                .setNegativeButton("Не отправлять", (d, w) -> choose(activity, false, changed))
                .setOnCancelListener(d -> choose(activity, false, changed)).show();
    }
    static void promptOnce(android.app.Activity activity) {
        try (CatalogReports reports = new CatalogReports(activity)) {
            if (!reports.prompted()) ask(activity, () -> {});
            else if (reports.enabled()) offerSaved(activity);
        } catch (RuntimeException error) { recordFailure(activity); }
    }

}
