package ru.local.lentacashback;

import android.graphics.Color;

public final class PerekrestokActivity extends PyaterochkaActivity {
    static final String STORAGE = "store_perekrestok_v1";
    @Override protected String storeName() { return "Перекрёсток"; }
    @Override protected int storeColor() { return Color.rgb(0, 117, 77); }
    @Override protected String storageName() { return STORAGE; }
    @Override protected String receiptPrefix() { return "Покупка в Перекрёстке"; }
    @Override protected String categoryTitle() { return "Категории Перекрёстка"; }
    @Override protected String receiptNamespace() { return "perekrestok"; }
}
