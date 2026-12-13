package ru.local.lentacashback;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class MagnitProductCategoriesTest {
    public static void main(String[] args) {
        String[][] cases = {
            {"Молоко пастеризованное 3,2%", "Молочный прилавок"},
            {"  СЫР\u00a0творожный  ", "Молочный прилавок"},
            {"Яйцо куриное С1", "Молочный прилавок"},
            {"Сметана 20%", "Молочный прилавок"},
            {"Напиток овсяный", "Молочный прилавок"},
            {"Шоколад молочный", "Сладости"},
            {"Печенье со сметаной", "Сладости"},
            {"Печень говяжья", "Птица, мясо"},
            {"Чипсы картофельные со вкусом сыра", "Снеки"},
            {"Мороженое со вкусом клубники", "Заморозка"},
            {"Смесь овощная быстрозамороженная", "Заморозка"},
            {"Пельмени с говядиной", "Заморозка"},
            {"Корм для кошек влажный с говядиной", "Для животных"},
            {"Подгузники детские", "Для детей"},
            {"Пюре яблочное детское с 4 месяцев", "Для детей"},
            {"Шампунь с молоком", "Гигиена и уход"},
            {"Гель для стирки", "Для дома и не только"},
            {"Салфетки влажные", "Гигиена и уход"},
            {"Салфетки бумажные", "Гигиена и уход"},
            {"Мыло туалетное", "Гигиена и уход"},
            {"Туалетная бумага", "Гигиена и уход"},
            {"Вино белое", "Алкоголь"},
            {"Пиво безалкогольное", "Вода и напитки"},
            {"Лимонад Тархун", "Вода и напитки"},
            {"Квас хлебный", "Вода и напитки"},
            {"Сок яблочный", "Вода и напитки"},
            {"Тунец в собственном соку", "Консервы"},
            {"Огурцы маринованные", "Консервы"},
            {"Огурцы свежие", "Овощи и фрукты"},
            {"Бананы", "Овощи и фрукты"},
            {"Салат листовой", "Овощи и фрукты"},
            {"Салат готовый Оливье", "Готовая еда"},
            {"Хлеб пшеничный", "Хлеб и выпечка"},
            {"Макароны", "Бакалея"},
            {"Мука пшеничная", "Бакалея"},
            {"Масло подсолнечное", "Бакалея"},
            {"Масло сливочное", "Молочный прилавок"},
            {"Перец черный молотый", "Бакалея"},
            {"Перец болгарский", "Овощи и фрукты"},
            {"Чай черный", "Чай, кофе, какао"},
            {"Кофе зерновой", "Чай, кофе, какао"},
            {"Филе куриное", "Птица, мясо"},
            {"Филе минтая", "Рыба, морепродукты"},
            {"Филе минтая мороженое", "Заморозка"},
            {"Сельдь слабосоленая", "Рыба, морепродукты"},
            {"Жидкое мыло с молоком", "Гигиена и уход"},
            {"Яйцо из молочной шоколадной глазури с игрушкой", "Сладости"},
            {"Салат Рукола", "Овощи и фрукты"},
            {"Сельдерей стебель", "Овощи и фрукты"},
            {"Авокадо", "Овощи и фрукты"},
            {"Тараллини с томатом и травами", "Сладости"},
            {"Сушки ванильные", "Сладости"},
            {"Изюм", "Сладости"},
            {"Игрушка детская", "Для детей"},
            {"Молоко сгущенное со вкусом фисташкового пломбира", "Молочный прилавок"},
            {"Товар без названия", "Категория товара не определена"},
            {"ABC123", "Категория товара не определена"},
            {"", "Категория товара не определена"},
            {null, "Категория товара не определена"}
        };
        for (String[] row : cases) {
            check(row[1].equals(MagnitProductCategories.category(row[0])), "Wrong category: " + row[0]);
        }
        LocalDate date = LocalDate.now().minusDays(1);
        PurchaseTotals.Receipt receipt = new PurchaseTotals.Receipt("one", date.toString(), Arrays.asList(
            new PurchaseTotals.Item("Молоко 3,2%", 100.10),
            new PurchaseTotals.Item("Молоко 3,2%", -10.10),
            new PurchaseTotals.Item("Молоко 2,5%", 0.20),
            new PurchaseTotals.Item("Сметана 20%", 80),
            new PurchaseTotals.Item("Шоколад молочный", 40.30),
            new PurchaseTotals.Item("ABC123", 0)));
        PurchaseTotals.Receipt older = new PurchaseTotals.Receipt("old", date.minusDays(1).toString(),
            Arrays.asList(new PurchaseTotals.Item("Молоко", 999)));
        PurchaseTotals.Receipt summary = new PurchaseTotals.Receipt("summary", date.toString(), Collections.emptyList(), 500.0);
        PurchaseTotals.Report report = PurchaseTotals.calculate(Arrays.asList(receipt, receipt, older, summary),
            Arrays.asList("Кисломолочка"), date, date);
        List<PurchaseTotals.CategoryTotal> groups = CatalogMerchandise.group("magnit", report.unmatchedProducts, Collections.emptyMap(), Collections.emptyMap());
        check(groups.size() == 3, "Missing or duplicate product groups");
        check(groups.get(0).name.equals("Молочный прилавок"), "Groups not sorted by spend");
        check(groups.get(0).cents == 9020 && groups.get(0).items == 3, "Aggregation/return/kopecks changed");
        check(groups.get(0).products.size() == 2, "Repeated product incorrectly split");
        check(report.categories.get(0).items == 1 && report.categories.get(0).cents == 8000, "Cashback grouping changed");
        long cents = 0; int items = 0; Set<String> seen = new HashSet<>();
        for (PurchaseTotals.CategoryTotal group : groups) {
            cents += group.cents; items += group.items;
            for (String key : group.products.keySet()) {
                check(seen.add(key), "Product counted in two fallback groups");
                check(!key.contains("сметана"), "Cashback product duplicated in fallback");
            }
        }
        check(cents == report.unmatchedCents && items == report.unmatchedItems, "Fallback loses money/items");
        check(report.unitemizedCents == 50000, "Unitemized receipt incorrectly classified");
        check(report.totalCents == 21050, "Original report total changed");
        check(CatalogMerchandise.group("magnit", Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap()).isEmpty(), "Empty list creates groups");
        PurchaseTotals.Report noCashback = PurchaseTotals.calculate(Arrays.asList(receipt), Collections.emptyList(), date, date);
        long all = 0;
        for (PurchaseTotals.CategoryTotal group : CatalogMerchandise.group("magnit", noCashback.unmatchedProducts, Collections.emptyMap(), Collections.emptyMap())) all += group.cents;
        check(all == noCashback.totalCents, "Missing cashback categories loses goods");
        System.out.println("PASS: " + cases.length + " product category cases; fallback preserves dates, duplicates, returns, kopecks, unknowns and cashback priority.");
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
