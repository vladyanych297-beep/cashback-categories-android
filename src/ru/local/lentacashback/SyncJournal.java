package ru.local.lentacashback;

import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

/** Durable read checkpoints. Never contains credentials or submits a store selection. */
final class SyncJournal {
    private final SharedPreferences prefs;
    private final String prefix;
    private final int schema;
    SyncJournal(SharedPreferences prefs, String prefix, int schema) {
        this.prefs=prefs; this.prefix=prefix+"import_"; this.schema=schema;
    }
    private String key(String suffix) { return prefix+suffix; }
    private String now() { return LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")); }
    String state() { return prefs.getString(key("state"), "never"); }
    boolean running() { return "running".equals(state()); }
    boolean complete() { return "complete".equals(state()) && LocalDate.now().toString().equals(prefs.getString(key("end"), "")); }
    int count(String name) { return prefs.getInt(key(name),0); }
    String text(String name) { return prefs.getString(key(name),""); }
    void attempt() { prefs.edit().putString(key("attempt"),now()).putString(key("error"),"").apply(); }
    private final java.util.Set<String> seen = new java.util.HashSet<>();
    // A previous import can belong to another account. Only a full pass replaces the active list.
    JSONArray reconcile(JSONArray rows, String storageKey) {
        if (!running() || count("failed") != 0 || count("found") != count("read")+count("reused")) return rows;
        JSONArray active = new JSONArray();
        java.util.Set<String> unique = new java.util.HashSet<>();
        for (int i=0; i<rows.length(); i++) {
            JSONObject row=rows.optJSONObject(i);
            if (row==null) continue;
            String url=row.optString("url");
            if (!seen.contains(url) || !unique.add(url)) continue;
            try {
                LocalDate day=LocalDate.parse(row.optString("date"));
                if (!day.isBefore(AnalysisWindow.start(LocalDate.now())) && !day.isAfter(LocalDate.now())) active.put(row);
            } catch (Exception invalid) { return rows; }
        }
        if (active.length()!=rows.length()) {
            prefs.edit().putString(key("previous_receipts"),rows.toString()).putString(storageKey,active.toString()).apply();
        }
        return active;
    }
    void begin() {
        seen.clear();
        prefs.edit().putString(key("state"),"running").putString(key("start"),AnalysisWindow.start(LocalDate.now()).toString())
                .putString(key("end"),LocalDate.now().toString()).putString(key("error"),"")
                .putInt(key("found"),0).putInt(key("read"),0).putInt(key("reused"),0).putInt(key("failed"),0).apply();
    }
    void found(int number) { prefs.edit().putInt(key("found"),count("found")+Math.max(0,number)).apply(); }
    void reused() { increment("reused"); }
    void failed() { increment("failed"); }
    private void increment(String name) { prefs.edit().putInt(key(name),count(name)+1).apply(); }
    void interrupt(String message) {
        SharedPreferences.Editor edit=prefs.edit().putString(key("error"),message);
        if(running()) edit.putString(key("state"),"partial");
        edit.apply();
    }
    void recover() { if(running())interrupt("Предыдущее обновление прервано. Проверенные чеки сохранены."); }
    void finish(boolean complete) {
        prefs.edit().putString(key("state"),complete?"complete":"partial").putString(key("finished"),now()).apply();
    }
    void categoriesChecked() { prefs.edit().putString(key("categories"),now()).apply(); }
    private static String digest(String value) {
        try {
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return out.toString();
        } catch(Exception error) { throw new IllegalStateException(error); }
    }
    private String signature(JSONObject summary) {
        return digest(summary.optString("url")+"\n"+summary.optString("date")+"\n"+summary.optString("paid")+"\n"+summary.optString("itemsCount")+"\n"+summary.optString("fingerprint"));
    }
    private JSONObject checkpoints() {
        try { return new JSONObject(prefs.getString(key("verified"),"{}")); }
        catch(Exception invalid) { return new JSONObject(); }
    }
    private boolean usable(JSONObject row) {
        if(row==null || row.optString("url").isEmpty() || row.optBoolean("detailUnavailable") || row.optJSONArray("items")==null || row.optJSONArray("items").length()==0)return false;
        if (row.optString("url").startsWith("auchan:")) {
            JSONArray items=row.optJSONArray("items");
            for(int i=0;i<items.length();i++) {
                JSONObject item=items.optJSONObject(i);
                if(item==null || item.optString("name").isEmpty() || "Товар без названия".equals(item.optString("name")))return false;
            }
        }
        try { LocalDate date=LocalDate.parse(row.optString("date"));return !date.isAfter(LocalDate.now()); }
        catch(Exception invalid) { return false; }
    }
    boolean reusable(JSONObject summary, JSONArray receipts) {
        if(summary==null || summary.optString("url").isEmpty() || !summary.optBoolean("cacheable",true))return false;
        JSONObject saved=checkpoints().optJSONObject(digest(summary.optString("url")));
        if(saved==null || saved.optInt("schema")!=schema || !signature(summary).equals(saved.optString("summary")))return false;
        // An unchanged, previously verified old receipt cannot contribute to the current window.
        // Keep only its verified date when the store's list also includes older months.
        try {
            String excluded=saved.optString("outsideDate");
            if(!excluded.isEmpty() && LocalDate.parse(excluded).isBefore(AnalysisWindow.start(LocalDate.now())))return true;
        } catch(Exception invalid){return false;}
        for(int i=0;i<receipts.length();i++) {
            JSONObject row=receipts.optJSONObject(i);
            if(usable(row) && row.optString("url").equals(saved.optString("receipt")) && digest(row.toString()).equals(saved.optString("content"))){seen.add(row.optString("url"));return true;}
        }
        return false;
    }
    void read(JSONObject summary, JSONObject receipt) {
        increment("read");
        if(receipt!=null) seen.add(receipt.optString("url"));
        if(summary==null || summary.optString("url").isEmpty() || !summary.optBoolean("cacheable",true) || !usable(receipt))return;
        try {
            JSONObject all=checkpoints();
            // Bound storage without evicting a valid receipt or changing its data.
            if(all.length()>1000)all=new JSONObject();
            LocalDate date=LocalDate.parse(receipt.optString("date"));
            all.put(digest(summary.optString("url")),new JSONObject().put("schema",schema).put("summary",signature(summary))
                    .put("receipt",receipt.optString("url")).put("content",digest(receipt.toString()))
                    .put("outsideDate",date.isBefore(AnalysisWindow.start(LocalDate.now()))?date.toString():""));
            prefs.edit().putString(key("verified"),all.toString()).apply();
        } catch(Exception invalid) { throw new IllegalStateException(invalid); }
    }
}
