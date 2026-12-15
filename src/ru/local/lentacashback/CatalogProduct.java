package ru.local.lentacashback;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.Locale;

final class CatalogProduct {
    private CatalogProduct() {}
    static boolean chain(String value) {
        return "auchan".equals(value) || "lenta".equals(value) || "magnit".equals(value)
                || "perekrestok".equals(value) || "pyaterochka".equals(value);
    }
    static String chainForStore(String name) {
        switch (name) {
            case "Ашан": return "auchan";
            case "Лента": return "lenta";
            case "Магнит": return "magnit";
            case "Перекрёсток": return "perekrestok";
            case "Пятёрочка": return "pyaterochka";
            default: throw new IllegalArgumentException("Unknown retailer");
        }
    }
    static String unknownName(String chain, String value) {
        if (!chain(chain) || value == null) return "";
        for (int i = 0; i < value.length();) {
            int c = value.codePointAt(i); i += Character.charCount(c);
            int type = Character.getType(c);
            if (type == Character.CONTROL || type == Character.FORMAT || type == Character.SURROGATE
                    || type == Character.PRIVATE_USE || type == Character.UNASSIGNED) return "";
        }
        String name = Normalizer.normalize(value, Normalizer.Form.NFKC).replaceAll("[\\s\\p{Z}]+", " ").trim();
        int size = name.codePointCount(0, name.length());
        if (size < 2 || size > 300 || name.contains("@") || name.toLowerCase(Locale.ROOT).contains("http://")
                || name.toLowerCase(Locale.ROOT).contains("https://") || name.matches(".*\\+\\d[\\d ()-]{8,}.*")
                || name.equalsIgnoreCase("Товар без названия")) return "";
        return name;
    }
    static String productId(String chain, String value) {
        return "auchan".equals(chain) && value != null && value.matches("[0-9]{1,80}") ? value : "";
    }
    static String key(String chain, String name, String productId) {
        return key(chain, productId.isEmpty() ? name : name + "\u0000" + productId);
    }
    static String key(String chain, String name) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((chain + "\u0000"
                    + name.toLowerCase(Locale.ROOT).replace('ё', 'е')).getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : digest) out.append(String.format(Locale.ROOT, "%02x", b & 255));
            return out.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
