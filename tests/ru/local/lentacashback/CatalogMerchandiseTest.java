package ru.local.lentacashback;
import java.time.LocalDate;
import java.util.*;
public final class CatalogMerchandiseTest {
 public static void main(String[] args) {
  List<PurchaseTotals.Receipt> receipts=Arrays.asList(new PurchaseTotals.Receipt("1",LocalDate.now().toString(),Arrays.asList(new PurchaseTotals.Item("Редкий товар",123.45),new PurchaseTotals.Item("Другой товар",20))));
  PurchaseTotals.Report report=PurchaseTotals.calculate(receipts,Collections.emptyList(),LocalDate.now(),LocalDate.now());
  Map<String,String> dictionary=new HashMap<>();
  List<PurchaseTotals.CategoryTotal> before=CatalogMerchandise.group("auchan",report.unmatchedProducts,dictionary,Collections.emptyMap());
  check(before.size()==1 && before.get(0).items==2,"unresolved grouped");
  dictionary.put(CatalogMerchandise.key("РЕДКИЙ\u00a0ТОВАР"),"Отдел › Подкатегория");
  List<PurchaseTotals.CategoryTotal> after=CatalogMerchandise.group("auchan",report.unmatchedProducts,dictionary,Collections.emptyMap());
  check(after.size()==2 && after.get(0).name.equals("Отдел › Подкатегория"),"saved purchases reclassified");
  long sum=0;int items=0;for(PurchaseTotals.CategoryTotal row:after){sum+=row.cents;items+=row.items;}
  check(sum==report.totalCents && items==report.itemCount && report.totalCents==14345,"amounts preserved");
  check(CatalogMerchandise.category("magnit","Молоко тест",Collections.emptyMap(),Collections.emptyMap()).equals("Молочный прилавок"),"existing Magnit rules preserved");
  check(CatalogMerchandise.category("lenta","Молоко тест",Collections.emptyMap(),Collections.emptyMap()).equals("Категория товара не определена"),"no cross-chain rules");
  check(CatalogMerchandise.key("  МЁД  ").equals("мед"),"normalization");
  Map<String,String> rules=new HashMap<>();rules.put("молоко","Молочные продукты");rules.put("шоколад","Сладости");rules.put("сок ","Напитки");rules.put("багет","Хлеб и выпечка");
  check(CatalogMerchandise.category("lenta","Молоко шоколадное",Collections.emptyMap(),rules).equals("Молочные продукты · по названию"),"type before ingredient");
  check(CatalogMerchandise.category("lenta","Шоколад молочный",Collections.emptyMap(),rules).equals("Сладости · по названию"),"not milk by ingredient");
  check(CatalogMerchandise.category("lenta","Соковыжималка",Collections.emptyMap(),rules).equals("Категория товара не определена"),"word boundary");
  check(CatalogMerchandise.category("lenta","Сок 1л",Collections.emptyMap(),rules).equals("Напитки · по названию"),"whole type");
  dictionary.put(CatalogMerchandise.key("Молоко шоколадное"),"Официальная категория");
  check(CatalogMerchandise.category("lenta","Молоко шоколадное",dictionary,rules).equals("Официальная категория"),"official exact wins");
  Map<String,String> rare=new HashMap<>();rare.put("редкий товар","Группа этой сети");
  List<PurchaseTotals.CategoryTotal> inferred=CatalogMerchandise.group("auchan",report.unmatchedProducts,Collections.emptyMap(),rare);
  long preserved=0;for(PurchaseTotals.CategoryTotal row:inferred)preserved+=row.cents;
  check(preserved==report.totalCents,"inference preserves sums");
  System.out.println("CatalogMerchandiseTest PASS");
 }
 static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
}
