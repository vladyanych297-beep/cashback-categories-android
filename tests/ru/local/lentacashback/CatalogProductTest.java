package ru.local.lentacashback;

public final class CatalogProductTest {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) {
        check(!CatalogProduct.unknownName("magnit", "Молоко 3,2%").isEmpty(), "local type guess must not suppress official catalog lookup");
        check(CatalogProduct.unknownName("magnit", "Артикул неизвестной марки").equals("Артикул неизвестной марки"), "unknown Magnit merchandise");
        for (String chain : new String[]{"auchan", "lenta", "perekrestok", "pyaterochka"})
            check(!CatalogProduct.unknownName(chain, "Молоко 3,2%").isEmpty(), "retailer without merchandise dictionary: " + chain);
        for (String value : new String[]{"", "x", "Товар без названия", "x@y.ru", "HTTPS://example.org", "+79001234567", "А\nБ", "А\u200eБ"})
            check(CatalogProduct.unknownName("lenta", value).isEmpty(), "reject unsafe name");
        check(CatalogProduct.unknownName("other", "Молоко").isEmpty(), "reject unknown chain");
        check(CatalogProduct.unknownName("lenta", "  Молоко\u00a0  3%  ").equals("Молоко 3%"), "normalize whitespace");
        check(CatalogProduct.unknownName("lenta", new String(new char[301]).replace('\0', 'я')).isEmpty(), "name limit");
        check(CatalogProduct.key("lenta", "Молоко").equals(CatalogProduct.key("lenta", "молоко")), "case deduplication");
        check(!CatalogProduct.key("lenta", "молоко").equals(CatalogProduct.key("magnit", "молоко")), "retailer isolation");
        check(CatalogProduct.chainForStore("Перекрёсток").equals("perekrestok"), "separate X5 chain");
        System.out.println("CatalogProductTest PASS");
    }
}
