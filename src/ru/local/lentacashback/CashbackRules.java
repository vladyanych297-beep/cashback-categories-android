package ru.local.lentacashback;

import java.util.Locale;

final class CashbackRules {
    static String categoryKey(String name) {
        return isBase(name) ? "#base" : name.toLowerCase(Locale.ROOT).replace('ё','е')
                .replaceAll("[\\s\\p{Z}]+"," ").trim();
    }
    static boolean isBase(String name) {
        String text = name.toLowerCase(Locale.ROOT).replace('ё','е').replace('э','е').replace('\u00a0',' ').trim();
        return (text.contains("базов") && text.contains("кешбек")) || text.contains("за все покупки") || text.contains("на все покупки");
    }
}
