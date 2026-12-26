package ru.local.lentacashback;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class CatalogMerchandise {
    private CatalogMerchandise() {}
    static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replace('ё', 'е').replaceAll("[\\s\\p{Z}]+", " ").trim();
    }
    static String typeKey(String name) {
        return key(name).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
    static String category(String chain, String name, Map<String, String> dictionary, Map<String, String> rules) {
        String found = dictionary.get(key(name));
        if (found != null) return found;
        String normalized = ProductMatcher.receiptName(name);
        String typed = typeKey(normalized), best = "", category = null;
        for (Map.Entry<String, String> rule : rules.entrySet()) {
            String prefix = rule.getKey();
            boolean whole = prefix.endsWith(" ") || prefix.equals("молоко") || prefix.equals("йогурт") || prefix.equals("кефир");
            String text = whole ? prefix.trim() : prefix;
            if ("сметан".equals(text) && !typed.equals("сметана") && !typed.startsWith("сметана ")) continue;
            if (typed.startsWith(text) && (!whole || typed.length() == text.length() || !Character.isLetter(typed.charAt(text.length()))) && text.length() > best.length()) {
                best = text; category = rule.getValue();
            }
        }
        if (category != null) return category + " · по названию";
        return "magnit".equals(chain) ? MagnitProductCategories.category(normalized) : "Категория товара не определена";
    }
    static List<PurchaseTotals.CategoryTotal> group(String chain, Map<String, PurchaseTotals.ProductTotal> products,
                                                   Map<String, String> dictionary, Map<String, String> rules) {
        Map<String, PurchaseTotals.CategoryTotal> groups = new LinkedHashMap<>();
        for (Map.Entry<String, PurchaseTotals.ProductTotal> entry : products.entrySet()) {
            PurchaseTotals.ProductTotal product = entry.getValue();
            String name = category(chain, product.name, dictionary, rules);
            PurchaseTotals.CategoryTotal group = groups.get(name);
            if (group == null) { group = new PurchaseTotals.CategoryTotal(name); groups.put(name, group); }
            group.cents += product.cents; group.items += product.items; group.products.put(entry.getKey(), product);
        }
        List<PurchaseTotals.CategoryTotal> result = new ArrayList<>(groups.values());
        result.sort((a, b) -> { int amount = Long.compare(b.cents, a.cents); return amount != 0 ? amount : a.name.compareTo(b.name); });
        return result;
    }
}
