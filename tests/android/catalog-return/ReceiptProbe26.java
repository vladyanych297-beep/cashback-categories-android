package ru.local.lentacashback;
import org.json.*;
import java.util.*;
import java.nio.file.*;
public class ReceiptProbe26 {
 static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception{
  ReceiptNamesTest.main(args);
  check(CashbackRules.categoryKey("Базовый кешбэк").equals(CashbackRules.categoryKey("Базовый кэшбэк")), "duplicate base");
  for(String c:args){
   JSONObject item=new JSONObject().put("name","СМЕТ. 20%").put("paid",120);
   JSONArray list=new JSONArray().put(item);
   JSONArray history=new JSONArray().put(new JSONObject().put("date",java.time.LocalDate.now().toString()).put("items",list));
   JSONArray cats=new JSONArray().put(new JSONObject().put("name","Сметана").put("rate",5));
   check(RecommendationEngine.rank(history,cats).get(0).score==6.0,c+" spend");
   item.put("cashbackEligible",false);
   check(RecommendationEngine.rank(history,cats).get(0).score==0,c+" excluded");
   item.put("cashbackEligible",true).put("name","Товар без названия").put("catalogName","Сметана 20%");
   check(RecommendationEngine.rank(history,cats).get(0).score==6.0,c+" resolved");

   JSONObject snap=new JSONObject(new String(Files.readAllBytes(Paths.get("/data/local/tmp/qa1426/"+c+".json")),"UTF-8"));
   JSONArray rows=snap.getJSONArray("rules");
   Map<String,String> r=new HashMap<>(),d=new HashMap<>();
   for(int i=0;i<rows.length();i++){JSONObject o=rows.getJSONObject(i);r.put(o.getString("prefix")+(o.optBoolean("whole")?" ":""),o.getJSONArray("category").getString(0));}
   JSONArray ps=snap.getJSONArray("products");
   for(int i=0;i<ps.length();i++){JSONObject o=ps.getJSONObject(i);d.put(CatalogMerchandise.key(o.getString("name")),o.getJSONArray("category").getString(0));}
   for(String n:new String[]{"СМЕТ. 20% 300Г","Домик в деревне молоко 3,2%","КЕФ.1%","EPICA Йог. клубника","Твор. 5%"})
    check(CatalogMerchandise.category(c,n,d,r).startsWith("Молоч")||CatalogMerchandise.category(c,n,d,r).startsWith("Молоко"),c+n);
   for(String n:new String[]{"Молокоотсос ручной","Йогуртница","Соковыжималка тестовая","Товар Неизвестный"})
    check(!CatalogMerchandise.category(c,n,d,r).startsWith("Молоч")&&!CatalogMerchandise.category(c,n,d,r).startsWith("Молоко"),c+n);
   String n="Из пекарни: Багет контрольный";
   Map<String,String> old=new HashMap<>(r);old.remove("из пекарни багет ");
   String before=CatalogMerchandise.category(c,n,d,old),after=CatalogMerchandise.category(c,n,d,r);
   check(!before.equals(after)&&after.startsWith("Хлеб"),c+after);
   System.out.println("PASS "+c+" "+d.size()+" products "+r.size()+" rules");
  }
 }
}