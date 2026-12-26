package ru.local.lentacashback;
import java.util.*;
public final class ReceiptNamesTest {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) {
        String[][] pairs = {{"Сметана","СМЕТ. 20% 300Г"}, {"Молоко","Домик в деревне молоко 3,2%"},
            {"Творог","Простоквашино твор. 5%"}, {"Кефир","КЕФ.1%"}, {"Йогурты","EPICA Йог. клубника"},
            {"Молоко и сливки","МОЛ. 2,5%"}, {"Сметана, творог","Сметана 10%"}};
        for (String[] pair : pairs) check(ProductMatcher.matches(pair[0], pair[1]), pair[1]);
        for (String name : Arrays.asList("Молокоотсос", "Мол. шоколад", "Молоко сгущенное", "Молоко для тела", "Шоколад молочный"))
            check(!ProductMatcher.matches("Молоко",name), name);
        check(!ProductMatcher.matches("Йогурты","Йогуртница"),"device");
        check(!ProductMatcher.matches("Сметана","Соус сметанный"),"sauce");
        Map<String,String> rules = new HashMap<>();
        for (String type : Arrays.asList("молоко","сметан","йогурт","кефир","творог")) rules.put(type,"Молочные");
        for (String chain : Arrays.asList("auchan","lenta","magnit","perekrestok","pyaterochka")) {
            Map<String,String> dict = new HashMap<>();
            for (String[] pair : pairs) check(CatalogMerchandise.category(chain,pair[1],dict,rules).startsWith("Молочные"),chain+pair[1]);
            for (String n : Arrays.asList("Молокоотсос","Йогуртница","Сметанник"))
                check(!CatalogMerchandise.category(chain,n,dict,rules).startsWith("Молоч"),chain+n);
            dict.put("смет. 20% 300г","Уточнение");
            check(CatalogMerchandise.category(chain,pairs[0][1],dict,rules).equals("Уточнение"),chain);
        }
        System.out.println("PASS: receipt abbreviations, brands, exclusions and exact priority across five stores");
    }
}
