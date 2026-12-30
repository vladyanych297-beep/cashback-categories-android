package ru.local.lentacashback;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

final class CatalogDictionary extends SQLiteOpenHelper {
    static final int JOB_ID = 8122;
    static final long UPDATE_INTERVAL_MS = 6 * 3600000L;
    static final String[] CHAINS = {"auchan", "lenta", "magnit", "perekrestok", "pyaterochka"};
    private static final java.util.concurrent.ExecutorService WORK = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    CatalogDictionary(Context context) {
        super(context.getApplicationContext(), "catalog-dictionary.sqlite3", null, 3);
        setWriteAheadLoggingEnabled(true);
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE products(chain TEXT NOT NULL,name_key TEXT NOT NULL,category TEXT NOT NULL,PRIMARY KEY(chain,name_key))");
        createRules(db);
        createIdentities(db);
        db.execSQL("CREATE TABLE versions(chain TEXT PRIMARY KEY,revision TEXT NOT NULL DEFAULT '',checked INTEGER NOT NULL DEFAULT 0,next_attempt INTEGER NOT NULL DEFAULT 0,notice TEXT NOT NULL DEFAULT '',identity_revision INTEGER NOT NULL DEFAULT 0)");
        for (String chain : CHAINS) db.execSQL("INSERT INTO versions(chain) VALUES(?)", new Object[]{chain});
    }
    private static void createRules(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE rules(chain TEXT NOT NULL,prefix TEXT NOT NULL,category TEXT NOT NULL,PRIMARY KEY(chain,prefix))");
    }
    private static void createIdentities(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE identities(chain TEXT NOT NULL,product_id TEXT NOT NULL,name TEXT NOT NULL,category TEXT NOT NULL,source_url TEXT NOT NULL,PRIMARY KEY(chain,product_id))");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 1 || newVersion != 3) throw new IllegalStateException("Unsupported catalog schema");
        if (oldVersion == 1) { createRules(db); db.execSQL("UPDATE versions SET next_attempt=0,notice=''"); }
        if (oldVersion < 3) { createIdentities(db); db.execSQL("ALTER TABLE versions ADD COLUMN identity_revision INTEGER NOT NULL DEFAULT 0"); }
    }
    Map<String, String> identityNames(String chain) {
        Map<String, String> names = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT product_id,name FROM identities WHERE chain=?", new String[]{chain})) {
            while (c.moveToNext()) names.put(c.getString(0), c.getString(1));
        }
        return names;
    }
    JSONArray forAnalysis(String chain, JSONArray receipts) throws Exception {
        Map<String, String> names = identityNames(chain);
        JSONArray copy = new JSONArray(receipts.toString());
        for (int r = 0; r < copy.length(); r++) {
            JSONObject receipt = copy.optJSONObject(r);
            JSONArray items = receipt == null ? null : receipt.optJSONArray("items");
            if (items == null) continue;
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i); if (item == null) continue;
                item.remove("catalogName");
                String name = names.get(CatalogProduct.productId(chain, item.optString("productId")));
                if (name != null && !name.equals("Товар без названия")) {
                    item.put("catalogName", name);
                    if ("Товар без названия".equals(item.optString("name"))) item.put("cashbackEligible", true);
                }
            }
        }
        return copy;
    }
    void saveIdentities(CatalogReports.Batch batch, JSONArray results) throws Exception {
        java.util.List<ContentValues> rows = new java.util.ArrayList<>();
        for (int i = 0; i < results.length(); i++) {
            JSONObject result = results.getJSONObject(i);
            String id = batch.products.getJSONObject(i).optString("product_id");
            if (id.isEmpty() || !"official_exact".equals(result.optString("status"))) continue;
            if (!id.equals(result.getString("product_id")) || !id.equals(CatalogProduct.productId(batch.chain, id)))
                throw new java.io.IOException("Invalid product identity");
            String name = result.getString("product_name");
            ContentValues row = new ContentValues(); row.put("chain", batch.chain); row.put("product_id", id);
            row.put("name", name); row.put("category", categoryPath(batch.chain, name, result));
            row.put("source_url", result.getString("source_url")); rows.add(row);
        }
        SQLiteDatabase db = getWritableDatabase(); db.beginTransaction();
        try {
            for (ContentValues row : rows) if (db.insertWithOnConflict("identities", null, row, SQLiteDatabase.CONFLICT_REPLACE) == -1)
                throw new android.database.SQLException("Identity cache write failed");
            if (!rows.isEmpty()) db.execSQL("UPDATE versions SET identity_revision=identity_revision+1 WHERE chain=?", new Object[]{batch.chain});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    Map<String, String> rules(String chain) {
        Map<String, String> rows = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT prefix,category FROM rules WHERE chain=?", new String[]{chain})) {
            while (c.moveToNext()) rows.put(c.getString(0), c.getString(1));
        }
        return rows;
    }
    Map<String, String> products(String chain) {
        Map<String, String> rows = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT name_key,category FROM products WHERE chain=?", new String[]{chain})) {
            while (c.moveToNext()) rows.put(c.getString(0), c.getString(1));
        }
        return rows;
    }
    String revision(String chain) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT revision FROM versions WHERE chain=?", new String[]{chain})) {
            return c.moveToFirst() ? c.getString(0) : "";
        }
    }
    String analysisRevision(String chain) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT revision,identity_revision FROM versions WHERE chain=?", new String[]{chain})) {
            return c.moveToFirst() ? c.getString(0) + ":" + c.getLong(1) : "";
        }
    }
    String status(String chain) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT checked,notice,(SELECT COUNT(*) FROM products WHERE chain=?),(SELECT COUNT(*) FROM rules WHERE chain=?) FROM versions WHERE chain=?", new String[]{chain,chain,chain})) {
            if (!c.moveToFirst()) return "Справочник недоступен.";
            return (c.getLong(0) > 0 ? "Точных названий: " + c.getInt(2) + "; правил по названию: " + c.getInt(3) + ". " : "Справочник ещё не загружен. ") + c.getString(1);
        }
    }
    private boolean reserve(String chain, boolean force) {
        SQLiteDatabase db = getWritableDatabase(); db.beginTransaction();
        try {
            ContentValues row = new ContentValues(); row.put("next_attempt", System.currentTimeMillis() + UPDATE_INTERVAL_MS);
            int changed = db.update("versions", row, "chain=? AND next_attempt<=?", new String[]{chain, Long.toString(System.currentTimeMillis() + (force ? UPDATE_INTERVAL_MS : 0))});
            db.setTransactionSuccessful(); return changed == 1;
        } finally { db.endTransaction(); }
    }
    private void notice(String chain, String text) {
        ContentValues row = new ContentValues(); row.put("notice", text);
        row.put("next_attempt", System.currentTimeMillis() + 60000L);
        getWritableDatabase().update("versions", row, "chain=?", new String[]{chain});
    }
    private void checked(String chain) {
        ContentValues row = new ContentValues(); row.put("checked", System.currentTimeMillis()); row.put("notice", "");
        getWritableDatabase().update("versions", row, "chain=?", new String[]{chain});
    }
    void replace(String chain, JSONObject value) throws Exception {
        if (!CatalogProduct.chain(chain) || value.getInt("schema") != 1 || !chain.equals(value.getString("chain"))) throw new java.io.IOException("Invalid chain/schema");
        String revision = value.getString("revision");
        if (!revision.matches("[0-9a-f]{64}")) throw new java.io.IOException("Invalid revision");
        JSONArray entries = value.getJSONArray("products");
        if (entries.length() > 50000) throw new java.io.IOException("Catalog too large");
        Map<String, String> parsed = new HashMap<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject row = entries.getJSONObject(i);
            String name = row.getString("name");
            String category = categoryPath(chain, name, row);
            if (parsed.put(CatalogMerchandise.key(name), category) != null) throw new java.io.IOException("Duplicate name");
        }
        JSONArray definitions = value.optJSONArray("rules");
        Map<String, String> parsedRules = new HashMap<>();
        if (definitions != null) {
            if (definitions.length() > 1000) throw new java.io.IOException("Too many rules");
            for (int i = 0; i < definitions.length(); i++) {
                JSONObject row = definitions.getJSONObject(i);
                String prefix = row.getString("prefix");
                if (prefix.length() < 2 || prefix.length() > 80 || !CatalogMerchandise.typeKey(prefix).equals(prefix)) throw new java.io.IOException("Invalid prefix");
                if (row.has("whole") && !(row.get("whole") instanceof Boolean)) throw new java.io.IOException("Invalid boundary");
                JSONArray path = row.getJSONArray("category");
                if (path.length() < 1 || path.length() > 12) throw new java.io.IOException("Invalid category");
                StringBuilder category = new StringBuilder();
                for (int k = 0; k < path.length(); k++) {
                    String part = path.getString(k);
                    if (part.trim().isEmpty() || part.length() > 160 || hasControls(part)) throw new java.io.IOException("Invalid category");
                    if (k > 0) category.append(" › "); category.append(part);
                }
                if (parsedRules.containsKey(prefix) || parsedRules.containsKey(prefix + " ")) throw new java.io.IOException("Duplicate prefix");
                parsedRules.put(prefix + (row.optBoolean("whole") ? " " : ""), category.toString());
            }
        }
        SQLiteDatabase db = getWritableDatabase(); db.beginTransaction();
        try {
            JSONArray identities = value.optJSONArray("identities");
            if (identities != null) {
                if (!"auchan".equals(chain) || identities.length() > 50000) throw new java.io.IOException("Invalid identity list");
                for (int i = 0; i < identities.length(); i++) {
                    JSONObject item = identities.getJSONObject(i);
                    String id = item.getString("product_id"), name = item.getString("name");
                    if (id.isEmpty() || !id.equals(CatalogProduct.productId(chain, id))) throw new java.io.IOException("Invalid ID");
                    ContentValues identity = new ContentValues();
                    identity.put("chain", chain); identity.put("product_id", id); identity.put("name", name);
                    identity.put("category", categoryPath(chain, name, item));
                    identity.put("source_url", item.getString("source_url"));
                    db.insertWithOnConflict("identities", null, identity, SQLiteDatabase.CONFLICT_REPLACE);
                }
            }
            db.delete("rules", "chain=?", new String[]{chain});
            for (Map.Entry<String, String> rule : parsedRules.entrySet()) {
                ContentValues entry = new ContentValues(); entry.put("chain", chain); entry.put("prefix", rule.getKey()); entry.put("category", rule.getValue());
                db.insertOrThrow("rules", null, entry);
            }
            db.delete("products", "chain=?", new String[]{chain});
            for (Map.Entry<String, String> row : parsed.entrySet()) {
                ContentValues entry = new ContentValues(); entry.put("chain", chain); entry.put("name_key", row.getKey()); entry.put("category", row.getValue());
                db.insertOrThrow("products", null, entry);
            }
            ContentValues version = new ContentValues(); version.put("revision", revision); version.put("checked", System.currentTimeMillis()); version.put("notice", "");
            db.update("versions", version, "chain=?", new String[]{chain}); db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    private static String categoryPath(String chain, String name, JSONObject row) throws Exception {
        if (name.length() < 2 || name.length() > 300 || CatalogMerchandise.key(name).isEmpty() || hasControls(name)) throw new java.io.IOException("Invalid name");
        JSONArray path = row.getJSONArray("category");
        if (path.length() < 1 || path.length() > 12) throw new java.io.IOException("Invalid category");
        StringBuilder category = new StringBuilder();
        for (int j = 0; j < path.length(); j++) {
            String part = path.getString(j);
            if (part.trim().isEmpty() || part.length() > 160 || hasControls(part)) throw new java.io.IOException("Invalid category");
            if (j > 0) category.append(" › "); category.append(part);
        }
        URL source = new URL(row.getString("source_url"));
        String[] hosts = {"www.auchan.ru", "lenta.com", "magnit.ru", "www.perekrestok.ru", "5ka.ru"};
        int index = java.util.Arrays.asList(CHAINS).indexOf(chain);
        if (!"https".equals(source.getProtocol()) || !hosts[index].equals(source.getHost()) || source.getUserInfo() != null
                || (source.getPort() != -1 && source.getPort() != 443)) throw new java.io.IOException("Invalid source");
        return category.toString();
    }
    private static boolean hasControls(String text) {
        for (int i = 0; i < text.length(); i++) if (Character.isISOControl(text.charAt(i))) return true;
        return false;
    }
    boolean download(String chain, boolean force, CatalogDictionaryJob.Task task) {
        if (!CatalogProduct.chain(chain)) throw new IllegalArgumentException("Unknown retailer");
        if (!reserve(chain, force)) return true;
        HttpsURLConnection c = null;
        try {
            c = (HttpsURLConnection) new URL("https://94.180.57.229/v1/catalog/" + chain).openConnection();
            if (task != null) task.connection = c;
            c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(false);
            String revision = revision(chain);
            if (!revision.isEmpty()) c.setRequestProperty("If-None-Match", "\"" + revision + "\"");
            if (task != null && task.cancelled) return false;
            int code = c.getResponseCode();
            if (code == 304 && !revision.isEmpty()) { checked(chain); return true; }
            if (code == 503) { notice(chain, "Сервер готовит справочник. Проверим автоматически позже."); return false; }
            if (code != 200) throw new java.io.IOException("Catalog unavailable");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input = c.getInputStream()) {
                byte[] buffer = new byte[8192]; int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > MAX_BYTES || (task != null && task.cancelled)) throw new java.io.IOException("Catalog interrupted/oversize");
                    bytes.write(buffer, 0, count);
                }
            }
            if (task != null && task.cancelled) return false;
            replace(chain, new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8))); return true;
        } catch (Exception error) {
            android.util.Log.w("CatalogDictionary", "Download failed: " + chain + " " + error.getClass().getSimpleName());
            notice(chain, "Не удалось обновить справочник. Используем сохранённые данные; повторим автоматически."); return false;
        } finally { if (c != null) c.disconnect(); if (task != null) task.connection = null; }
    }
    static void refreshAll(Context context, boolean force, Runnable finished) {
        Context app = context.getApplicationContext();
        WORK.execute(() -> {
            try (CatalogDictionary catalog = new CatalogDictionary(app)) {
                for (String chain : CHAINS) catalog.download(chain, force, null);
            } catch (RuntimeException error) { android.util.Log.w("CatalogDictionary", "Catalog storage unavailable"); }
            finally { if (finished != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(finished); }
        });
    }
    static void refresh(Context context, String chain, Runnable finished) {
        if (!CatalogProduct.chain(chain)) throw new IllegalArgumentException("Unknown retailer");
        Context app = context.getApplicationContext();
        WORK.execute(() -> {
            try (CatalogDictionary catalog = new CatalogDictionary(app)) { catalog.download(chain, false, null); }
            catch (RuntimeException error) { android.util.Log.w("CatalogDictionary", "Catalog storage unavailable"); }
            finally { if (finished != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(finished); }
        });
    }
    // Also notice downloads made by the background job in a separate process.
    static void watchDashboard(android.view.View view, String chain, java.util.function.BooleanSupplier ready, Runnable redraw) {
        view.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {
            String seen;
            final Runnable poll = new Runnable() {
                public void run() {
                    if (!view.isAttachedToWindow()) return;
                    if (view.isShown() && view.hasWindowFocus() && ready.getAsBoolean()) {
                        try (CatalogDictionary db = new CatalogDictionary(view.getContext())) {
                            String latest = db.analysisRevision(chain);
                            if (!latest.equals(seen)) {
                                seen = latest;
                                redraw.run();
                            }
                        } catch (android.database.SQLException e) {
                            android.util.Log.w("CatalogDictionary", "Revision unavailable");
                        }
                    }
                    view.postDelayed(this, 5000);
                }
            };
            public void onViewAttachedToWindow(android.view.View v) { v.post(poll); }
            public void onViewDetachedFromWindow(android.view.View v) { v.removeCallbacks(poll); }
        });
        refresh(view.getContext(), chain, null);
    }

    static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        JobInfo pending = scheduler.getPendingJob(JOB_ID);
        if (pending == null || pending.getIntervalMillis() != UPDATE_INTERVAL_MS || pending.getInitialBackoffMillis() != 60000L)
            scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, CatalogDictionaryJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(UPDATE_INTERVAL_MS)
                    .setBackoffCriteria(60000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
    }
}
