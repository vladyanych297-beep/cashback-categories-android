package ru.local.lentacashback;

import android.app.Activity;
import android.os.Bundle;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

public final class CatalogRecognitionProbe extends Activity {
    static final String NAME = "Молоко пастеризованное ПРОСТОКВАШИНО 2,5%, без змж, 930мл";
    static int posts, gets;
    static boolean offline, identityMode;
    static final String GIMA_NAME = "Молоко пастеризованное питьевое «Маруся» отборное цельное 3,5-4,5% БЗМЖ охлажденное, 930 мл";
    static void check(boolean value, String name) { if (!value) throw new AssertionError(name); }
    void done(String message) {
        android.util.Log.i("CatalogRecognitionProbe", message);
        runOnUiThread(() -> { android.widget.TextView v = new android.widget.TextView(this); v.setText(message); setContentView(v); });
    }
    static JSONArray receipts() throws Exception {
        return new JSONArray().put(new JSONObject().put("date", "2026-12-15").put("items",
                new JSONArray().put(new JSONObject().put("name", NAME).put("paid", 99.99))));
    }
    static JSONObject response(CatalogReports.Batch batch, String status) throws Exception {
        return new JSONObject().put("accepted", batch.products.length()).put("inserted", 0).put("chain", batch.chain)
                .put("results", new JSONArray().put(new JSONObject().put("name", NAME).put("status", status)));
    }
    static JSONObject snapshot() throws Exception {
        return new JSONObject().put("schema", 1).put("chain", "lenta").put("revision", new String(new char[64]).replace('\0', 'a'))
                .put("rules", new JSONArray()).put("products", new JSONArray().put(new JSONObject().put("name", NAME)
                .put("category", new JSONArray().put("Молочные продукты, яйцо"))
                .put("source_url", "https://lenta.com/product/moloko-past-pitevoe-25-pet-bez-zmzh-rossiya-930ml-80424/")));
    }
    static JSONArray gimaReceipts() throws Exception {
        return new JSONArray().put(new JSONObject().put("date", java.time.LocalDate.now().toString()).put("items",
                new JSONArray().put(new JSONObject().put("name", "МОЛ").put("productId", "218787")
                        .put("paid", 99.99).put("discounted", false).put("cashbackEligible", true))));
    }
    static JSONObject gimaResult() throws Exception {
        return new JSONObject().put("name", "МОЛ").put("product_id", "218787").put("product_name", GIMA_NAME)
                .put("status", "official_exact").put("category", new JSONArray().put("Молочные продукты, яйца").put("Молоко, сливки").put("Молоко"))
                .put("source_url", "https://www.auchan.ru/product/moloko-marusya-otbornoe-3-5-4-5-930-ml/");
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        new Thread(() -> {
            try {
                // Only this isolated fixture package's databases are touched.
                deleteDatabase("catalog-reports.sqlite3"); deleteDatabase("catalog-dictionary.sqlite3");
                for (int version = 1; version <= 2; version++) {
                    deleteDatabase("catalog-dictionary.sqlite3");
                    try (android.database.sqlite.SQLiteDatabase old = openOrCreateDatabase("catalog-dictionary.sqlite3", MODE_PRIVATE, null)) {
                        old.execSQL("CREATE TABLE products(chain TEXT NOT NULL,name_key TEXT NOT NULL,category TEXT NOT NULL,PRIMARY KEY(chain,name_key))");
                        old.execSQL("CREATE TABLE versions(chain TEXT PRIMARY KEY,revision TEXT NOT NULL DEFAULT '',checked INTEGER NOT NULL DEFAULT 0,next_attempt INTEGER NOT NULL DEFAULT 0,notice TEXT NOT NULL DEFAULT '')");
                        if (version == 2) old.execSQL("CREATE TABLE rules(chain TEXT NOT NULL,prefix TEXT NOT NULL,category TEXT NOT NULL,PRIMARY KEY(chain,prefix))");
                        for (String chain : CatalogDictionary.CHAINS) old.execSQL("INSERT INTO versions(chain) VALUES(?)", new Object[]{chain});
                        old.execSQL("INSERT INTO products VALUES('magnit','старый товар','Старый отдел')"); old.setVersion(version);
                    }
                    try (CatalogDictionary catalog = new CatalogDictionary(this)) {
                        check(catalog.products("magnit").size() == 1 && catalog.identityNames("auchan").isEmpty(), "migration preserves catalog v" + version);
                        check(catalog.analysisRevision("auchan").endsWith(":0"), "migration identity revision v" + version);
                    }
                }
                deleteDatabase("catalog-dictionary.sqlite3");
                URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
                    @Override protected URLConnection openConnection(URL url) throws IOException {
                        if (offline) throw new IOException("Fixture offline");
                        return new HttpsURLConnection(url) {
                            final ByteArrayOutputStream request = new ByteArrayOutputStream();
                            @Override public void disconnect() {} @Override public boolean usingProxy() { return false; }
                            @Override public void connect() {} @Override public String getCipherSuite() { return "fixture"; }
                            @Override public java.security.cert.Certificate[] getLocalCertificates() { return null; }
                            @Override public java.security.cert.Certificate[] getServerCertificates() { return null; }
                            @Override public OutputStream getOutputStream() { return request; }
                            @Override public int getResponseCode() { return 200; }
                            @Override public InputStream getInputStream() throws IOException {
                                try {
                                    JSONObject body;
                                    if (identityMode) {
                                        if (url.getPath().equals("/v1/recognize-products")) {
                                            posts++;
                                            JSONObject sent = new JSONObject(new String(request.toByteArray(), StandardCharsets.UTF_8));
                                            JSONObject item = sent.getJSONArray("products").getJSONObject(0);
                                            check("auchan".equals(sent.getString("chain")) && item.length() == 2
                                                    && "218787".equals(item.getString("product_id")), "only name and GIMA sent");
                                            body = new JSONObject().put("accepted", 1).put("inserted", 0).put("chain", "auchan")
                                                    .put("results", new JSONArray().put(gimaResult()));
                                        } else {
                                            check(url.getPath().equals("/v1/catalog/auchan"), "only Auchan dictionary fetched for GIMA");
                                            gets++;
                                            JSONObject row = gimaResult(); row.put("name", GIMA_NAME); row.remove("product_id"); row.remove("status"); row.remove("product_name");
                                            body = new JSONObject().put("schema", 1).put("chain", "auchan")
                                                    .put("revision", new String(new char[64]).replace('\0', 'b'))
                                                    .put("rules", new JSONArray()).put("products", new JSONArray().put(row));
                                        }
                                    } else if (url.getPath().equals("/v1/recognize-products")) {
                                        posts++;
                                        JSONObject sent = new JSONObject(new String(request.toByteArray(), StandardCharsets.UTF_8));
                                        check(sent.length() == 3 && sent.getInt("consent_version") == 4, "minimal renewed consent payload");
                                        check("lenta".equals(sent.getString("chain")), "chain preserved");
                                        check(sent.getJSONArray("products").getJSONObject(0).length() == 1, "no receipt metadata sent");
                                        CatalogReports.Batch b = new CatalogReports.Batch(); b.chain = "lenta";
                                        b.products.put(new JSONObject().put("name", NAME)); body = response(b, "official_exact");
                                    } else {
                                        check(url.getPath().equals("/v1/catalog/lenta"), "only own dictionary fetched");
                                        gets++; body = snapshot();
                                    }
                                    return new ByteArrayInputStream(body.toString().getBytes(StandardCharsets.UTF_8));
                                } catch (Exception e) { throw new IOException(e); }
                            }
                        };
                    }
                } : null);
                try (CatalogReports reports = new CatalogReports(this)) {
                    reports.getWritableDatabase().execSQL("UPDATE settings SET consent=3,prompted=3 WHERE id=1");
                    check(!reports.enabled() && !reports.prompted(), "old permission cannot authorize retailer search");
                    reports.consent(true); reports.enqueue("lenta", receipts());
                    CatalogReports.Batch b = reports.batch(); check(b.products.length() == 1, "unknown enqueued");
                    JSONObject valid = response(b, "official_exact");
                    check(CatalogRecognition.validate(b, valid) == 1, "validated exact result");
                    for (int mode = 0; mode < 4; mode++) {
                        JSONObject bad = response(b, "official_exact");
                        if (mode == 0) bad.put("accepted", 0);
                        if (mode == 1) bad.put("chain", "magnit");
                        if (mode == 2) bad.getJSONArray("results").getJSONObject(0).put("name", "Другой товар");
                        if (mode == 3) bad.getJSONArray("results").getJSONObject(0).put("status", "guess");
                        boolean rejected = false; try { CatalogRecognition.validate(b, bad); } catch (IOException expected) { rejected = true; }
                        check(rejected && reports.batch().products.length() == 1, "bad response preserves queue " + mode);
                    }
                    reports.acknowledge(b, response(b, "lookup_deferred").getJSONArray("results"));
                    check(reports.batch().products.length() == 1, "deadline deferral never discards names");
                    reports.acknowledge(b);
                    reports.enqueue("lenta", receipts());
                    check(reports.batch().products.length() == 0, "unchanged product not sent again");
                    reports.consent(false);
                    reports.consent(true);
                    reports.enqueue("lenta", receipts());
                    offline = true;
                    boolean failed = false;
                    try { CatalogRecognition.drain(reports, new CatalogRecognition.Task(), 1); } catch (IOException expected) { failed = true; }
                    check(failed && reports.batch().products.length() == 1, "offline queue preserved");
                    offline = false;
                    CatalogRecognition.Task cancelled = new CatalogRecognition.Task(); cancelled.cancel();
                    CatalogRecognition.drain(reports, cancelled, 1);
                    check(posts == 0 && reports.batch().products.length() == 1, "cancel does not send or acknowledge");
                    CatalogRecognition.drain(reports, new CatalogRecognition.Task(), 1);
                    check(posts == 1 && gets == 1 && reports.batch().products.length() == 0, "immediate request and return before completion");
                    try (CatalogDictionary catalog = new CatalogDictionary(this)) {
                        check(catalog.products("lenta").containsKey(CatalogMerchandise.key(NAME)), "exact category downloaded");
                        check(catalog.products("magnit").isEmpty(), "no cross-chain results");
                    }
                    reports.enqueue("lenta", receipts());
                    check(reports.batch().products.length() == 0, "known exact product not sent again");
                    identityMode = true;
                    JSONArray originals = gimaReceipts(); String frozen = originals.toString();
                    reports.enqueue("auchan", originals);
                    CatalogReports.Batch identified = reports.batch();
                    check(identified.products.getJSONObject(0).getString("product_id").equals("218787"), "GIMA survives encrypted queue");
                    JSONObject wrongId = new JSONObject().put("accepted", 1).put("inserted", 0).put("chain", "auchan")
                            .put("results", new JSONArray().put(gimaResult().put("product_id", "999")));
                    boolean rejected = false; try { CatalogRecognition.validate(identified, wrongId); } catch (IOException expected) { rejected = true; }
                    check(rejected && reports.batch().products.length() == 1, "wrong GIMA cannot acknowledge queue");
                    CatalogRecognition.drain(reports, new CatalogRecognition.Task(), 1);
                    try (CatalogDictionary catalog = new CatalogDictionary(this)) {
                        check(catalog.analysisRevision("auchan").endsWith(":1"), "identity update changes analysis revision");
                        check(catalog.identityNames("auchan").get("218787").equals(GIMA_NAME), "official GIMA identity cached");
                        check(catalog.identityNames("magnit").isEmpty(), "GIMA retailer isolation");
                        JSONArray analyzed = catalog.forAnalysis("auchan", originals);
                        JSONObject item = analyzed.getJSONObject(0).getJSONArray("items").getJSONObject(0);
                        check(item.getString("name").equals("МОЛ") && item.getString("catalogName").equals(GIMA_NAME), "display original and analysis identity separate");
                        check(originals.toString().equals(frozen), "saved receipts never mutated");
                        JSONObject category = new JSONObject().put("name", "Молоко").put("rate", 10).put("allowsDiscounted", false).put("eligibilityUnverified", true);
                        check(!RecommendationEngine.eligible(category, originals.getJSONObject(0).getJSONArray("items").getJSONObject(0)), "abbreviated baseline is not guessed");
                        check(RecommendationEngine.eligible(category, item), "official name participates in existing matching rules");
                        java.util.List<RecommendationEngine.Recommendation> ranked = RecommendationEngine.rank(analyzed, new JSONArray().put(category));
                        check(ranked.size() == 1 && ranked.get(0).items == 1 && Math.abs(ranked.get(0).spend - 99.99) < .001
                                && ranked.get(0).upperBound, "recalculated recommendation preserves paid and uncertainty");
                        item.put("discounted", true); check(!RecommendationEngine.eligible(category, item), "discount exclusion preserved");
                        item.put("discounted", false).put("cashbackEligible", false); check(!RecommendationEngine.eligible(category, item), "cashback exclusion preserved");
                        item.put("cashbackEligible", true).put("paid", 0); check(!RecommendationEngine.eligible(category, item), "zero paid guard preserved");
                        JSONArray other = gimaReceipts(); other.getJSONObject(0).getJSONArray("items").getJSONObject(0).put("productId", "999");
                        check(!catalog.forAnalysis("auchan", other).getJSONObject(0).getJSONArray("items").getJSONObject(0).has("catalogName"), "same short name different SKU never aliases");
                        check(!catalog.products("auchan").containsKey("мол"), "no name-only abbreviated alias");
                    }
                    reports.enqueue("auchan", originals); check(reports.batch().products.length() == 0, "known GIMA not resent");
                    check(!CatalogProduct.key("auchan", "МОЛ", "218787").equals(CatalogProduct.key("auchan", "МОЛ", "999")), "queue separates same-name SKUs");
                    reports.consent(false);
                }
                done("IMMEDIATE_GIMA_RECOMMENDATION_RETURN_RETRY_CONSENT_ISOLATION_PASS");
            } catch (Throwable e) { done("IMMEDIATE_FAIL " + e.getClass().getSimpleName() + ": " + e.getMessage()); }
        }).start();
    }
}
