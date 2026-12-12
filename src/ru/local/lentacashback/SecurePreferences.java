package ru.local.lentacashback;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Values are authenticated with both their namespace and preference key. No plaintext fallback. */
final class SecurePreferences implements SharedPreferences {
    static final String KEY_ALIAS = "esi_cashback_free_aes_v1";
    static final String[] STORES = {"MainActivity", "lenta_purchase_report_v1", "store_magnit_v1", "store_pyaterochka_v1", "store_auchan_v1", "demo_report"};
    private final SharedPreferences disk;
    private final String namespace;
    private final Map<OnSharedPreferenceChangeListener, OnSharedPreferenceChangeListener> listeners = new HashMap<>();

    static SharedPreferences open(Context context, String name) { return new SecurePreferences(context, name); }
    private SecurePreferences(Context context, String name) {
        namespace = name;
        disk = context.getSharedPreferences("secure_" + name, Context.MODE_PRIVATE);
    }
    private static synchronized SecretKey key(boolean create) throws Exception {
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore"); keys.load(null);
        if (keys.containsAlias(KEY_ALIAS)) return (SecretKey) keys.getKey(KEY_ALIAS, null);
        if (!create) throw new IllegalStateException("Storage key is unavailable");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }
    static synchronized void deleteKey() throws Exception {
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore"); keys.load(null); keys.deleteEntry(KEY_ALIAS);
    }
    private byte[] aad(String name) { return (namespace + "\u0000" + name).getBytes(StandardCharsets.UTF_8); }
    String seal(String name, Object value) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key(true)); cipher.updateAAD(aad(name));
            String json = new JSONArray().put(value instanceof Set ? new JSONArray((Set<?>) value) : value).toString();
            return "v1:" + Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(cipher.doFinal(json.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
        } catch (Exception error) { throw new IllegalStateException("Не удалось защитить данные на устройстве.", error); }
    }
    private Object read(String name) {
        String sealed = disk.getString(name, null);
        if (sealed == null) return null;
        return unseal(name, sealed);
    }
    Object unseal(String name, String sealed) {
        try {
            String[] parts = sealed.split(":", -1);
            if (parts.length != 3 || !parts[0].equals("v1")) throw new IllegalStateException("Unknown storage format");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, Base64.decode(parts[1], Base64.NO_WRAP)));
            cipher.updateAAD(aad(name));
            Object value = new JSONArray(new String(cipher.doFinal(Base64.decode(parts[2], Base64.NO_WRAP)), StandardCharsets.UTF_8)).get(0);
            if (value instanceof JSONArray) {
                Set<String> result = new HashSet<>(); JSONArray rows = (JSONArray) value;
                for (int i = 0; i < rows.length(); i++) result.add(rows.getString(i));
                return result;
            }
            return value == JSONObject.NULL ? null : value;
        } catch (Exception error) { throw new IllegalStateException("Не удалось прочитать защищённые данные. Удалите локальные данные через настройки приложения и загрузите чеки заново.", error); }
    }
    @Override public Map<String, ?> getAll() {
        Map<String, Object> result = new HashMap<>(); for (String name : disk.getAll().keySet()) result.put(name, read(name)); return result;
    }
    @Override public String getString(String name, String fallback) { Object value = read(name); return value == null ? fallback : (String) value; }
    @SuppressWarnings("unchecked") @Override public Set<String> getStringSet(String name, Set<String> fallback) {
        Object value = read(name); return value == null ? fallback : new HashSet<>((Set<String>) value);
    }
    @Override public int getInt(String name, int fallback) { Object value = read(name); return value == null ? fallback : ((Number) value).intValue(); }
    @Override public long getLong(String name, long fallback) { Object value = read(name); return value == null ? fallback : ((Number) value).longValue(); }
    @Override public float getFloat(String name, float fallback) { Object value = read(name); return value == null ? fallback : ((Number) value).floatValue(); }
    @Override public boolean getBoolean(String name, boolean fallback) { Object value = read(name); return value == null ? fallback : (Boolean) value; }
    @Override public boolean contains(String name) { return disk.contains(name); }
    @Override public Editor edit() {
        return new Editor() {
            private final Editor editor = disk.edit();
            private Editor put(String name, Object value) { if (value == null) editor.remove(name); else editor.putString(name, seal(name, value)); return this; }
            @Override public Editor putString(String name, String value) { return put(name, value); }
            @Override public Editor putStringSet(String name, Set<String> value) { return put(name, value); }
            @Override public Editor putInt(String name, int value) { return put(name, value); }
            @Override public Editor putLong(String name, long value) { return put(name, value); }
            @Override public Editor putFloat(String name, float value) { return put(name, value); }
            @Override public Editor putBoolean(String name, boolean value) { return put(name, value); }
            @Override public Editor remove(String name) { editor.remove(name); return this; }
            @Override public Editor clear() { editor.clear(); return this; }
            @Override public boolean commit() { return editor.commit(); }
            @Override public void apply() { editor.apply(); }
        };
    }
    @Override public synchronized void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        OnSharedPreferenceChangeListener wrapped = (prefs, name) -> listener.onSharedPreferenceChanged(this, name);
        OnSharedPreferenceChangeListener previous = listeners.put(listener, wrapped);
        if (previous != null) disk.unregisterOnSharedPreferenceChangeListener(previous);
        disk.registerOnSharedPreferenceChangeListener(wrapped);
    }
    @Override public synchronized void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        OnSharedPreferenceChangeListener wrapped = listeners.remove(listener); if (wrapped != null) disk.unregisterOnSharedPreferenceChangeListener(wrapped);
    }
}
