package ru.local.lentacashback;
import android.app.Activity;
import android.os.Bundle;
import org.json.*;
import java.util.*;
public final class CatalogReturnProbe extends Activity {
 static void check(boolean value,String name){if(!value)throw new AssertionError(name);}
 void done(String text){android.util.Log.i("CatalogReturnProbe",text);runOnUiThread(()->{android.widget.TextView v=new android.widget.TextView(this);v.setText(text);setContentView(v);});}
 static JSONObject snapshot(String chain,String name,String category)throws Exception{
  String[] hosts={"www.auchan.ru","lenta.com","magnit.ru","www.perekrestok.ru","5ka.ru"};
  int i=Arrays.asList(CatalogDictionary.CHAINS).indexOf(chain);
  return new JSONObject().put("schema",1).put("chain",chain).put("revision",String.join("",Collections.nCopies(64,"a")))
   .put("products",new JSONArray().put(new JSONObject().put("name",name).put("category",new JSONArray().put(category)).put("source_url","https://"+hosts[i]+"/catalog/qa")))
   .put("rules",new JSONArray().put(new JSONObject().put("prefix","пример").put("category",new JSONArray().put(category))));
 }
 @Override public void onCreate(Bundle state){super.onCreate(state);new Thread(()->{
  try{
   String phase=getIntent().getStringExtra("phase");
   if("full".equals(phase)){
    // Only the isolated fixture package is reset, never the real application.
    deleteDatabase("catalog-dictionary.sqlite3");
    try(android.database.sqlite.SQLiteDatabase old=openOrCreateDatabase("catalog-dictionary.sqlite3",MODE_PRIVATE,null)){
     old.execSQL("CREATE TABLE products(chain TEXT NOT NULL,name_key TEXT NOT NULL,category TEXT NOT NULL,PRIMARY KEY(chain,name_key))");
     old.execSQL("CREATE TABLE versions(chain TEXT PRIMARY KEY,revision TEXT NOT NULL DEFAULT '',checked INTEGER NOT NULL DEFAULT 0,next_attempt INTEGER NOT NULL DEFAULT 0,notice TEXT NOT NULL DEFAULT '')");
     for(String chain:CatalogDictionary.CHAINS)old.execSQL("INSERT INTO versions(chain,next_attempt) VALUES(?,?)",new Object[]{chain,Long.MAX_VALUE});
     old.execSQL("INSERT INTO products VALUES('magnit','старый товар','Старый отдел')");old.setVersion(1);
    }
   }
   try(CatalogDictionary d=new CatalogDictionary(this)){
    if("offline".equals(phase)){
     String before=d.revision("magnit");int count=d.rules("magnit").size();
     java.net.URL.setURLStreamHandlerFactory(protocol->"https".equals(protocol)?new java.net.URLStreamHandler(){
      @Override protected java.net.URLConnection openConnection(java.net.URL url)throws java.io.IOException{throw new java.io.IOException("Simulated offline fixture");}
     }:null);
     check(!d.download("magnit",true,null),"network failure reported");
     check(before.equals(d.revision("magnit"))&&count==d.rules("magnit").size(),"cache on failure");
     try(android.database.Cursor c=d.getReadableDatabase().rawQuery("SELECT next_attempt FROM versions WHERE chain='magnit'",null)) {
      c.moveToFirst();long retry=c.getLong(0)-System.currentTimeMillis();
      check(retry>0 && retry<=60000,"failed download retries within one minute");
     }
     done("CATALOG_SIMULATED_NETWORK_FAILURE_CACHE_PASS");return;
    }
    if("read".equals(phase)){
     check(d.products("magnit").size()>8000,"official catalog restart");
     for(String chain:CatalogDictionary.CHAINS)check(d.rules(chain).size()>100,"five chain rules restart");
     done("CATALOG_RESTART_PASS");return;
    }
    check(d.products("magnit").containsKey("старый товар"),"v1 migration preserved cache");
    try(android.database.Cursor c=d.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM versions WHERE next_attempt=0",null)){c.moveToFirst();check(c.getInt(0)==5,"migration reactivates stopped chains");}
    for(String chain:CatalogDictionary.CHAINS){
     d.replace(chain,snapshot(chain,"Синтетический товар QA","Отдел "+chain));
     check(CatalogMerchandise.category(chain,"Пример товара",d.products(chain),d.rules(chain)).equals("Отдел "+chain+" · по названию"),"retailer-local rules");
    }
    for(int mode=0;mode<8;mode++){
     JSONObject bad=snapshot("magnit","Синтетический товар QA","Новый отдел");
     if(mode==0)bad.put("chain","lenta");
     if(mode==1)bad.getJSONArray("products").getJSONObject(0).put("source_url","https://evil.example/x");
     if(mode==2)bad.getJSONArray("products").getJSONObject(0).put("category",new JSONArray());
     if(mode==3)bad.getJSONArray("products").put(bad.getJSONArray("products").getJSONObject(0));
     if(mode==4)bad.getJSONArray("products").getJSONObject(0).put("name","  ");
     if(mode==5)bad.getJSONArray("rules").getJSONObject(0).put("prefix",".*");
     if(mode==6)bad.getJSONArray("rules").getJSONObject(0).put("category",new JSONArray());
     if(mode==7)bad.getJSONArray("rules").put(new JSONObject().put("prefix","пример").put("whole",true).put("category",new JSONArray().put("Конфликт")));
     boolean rejected=false;try{d.replace("magnit",bad);}catch(Exception expected){rejected=true;}
     check(rejected&&d.products("magnit").get(CatalogMerchandise.key("Синтетический товар QA")).equals("Отдел magnit")&&d.rules("magnit").get("пример").equals("Отдел magnit"),"atomic invalid "+mode);
    }
    try(CatalogReports reports=new CatalogReports(this)){
     reports.consent(false);
     reports.getWritableDatabase().execSQL("UPDATE settings SET consent=2,prompted=2 WHERE id=1");
     check(!reports.enabled()&&!reports.prompted(),"expanded consent renewal");
     reports.getWritableDatabase().execSQL("UPDATE settings SET consent=0,prompted=2 WHERE id=1");
     check(!reports.enabled()&&reports.prompted(),"old decline preserved");
     reports.consent(true);
     for(String chain:CatalogDictionary.CHAINS)reports.enqueue(chain,CatalogReportingProbe.receipts("Неизвестный синтетический товар QA"));
     Set<String> seen=new HashSet<>();
     for(int i=0;i<5;i++){CatalogReports.Batch b=reports.batch();check(b.products.length()==1,"one isolated batch");seen.add(b.chain);reports.acknowledge(b);}
     check(seen.size()==5&&reports.batch().products.length()==0,"all five queues isolated");reports.consent(false);
    }
    String untouched=d.revision("lenta");
    check(d.download("magnit",true,null)&&d.products("magnit").size()>8000,"real trusted HTTPS");
    check(d.revision("lenta").equals(untouched),"download chain isolation");
    for(String chain:CatalogDictionary.CHAINS){
     check(d.download(chain,true,null),"five feeds HTTPS "+chain);
     check(d.rules(chain).size()>100,"loaded retailer rules "+chain);
     String rev=d.revision(chain);check(d.download(chain,true,null)&&d.revision(chain).equals(rev),"ETag304 "+chain);
     check(!CatalogMerchandise.category(chain,"Молоко 1л",d.products(chain),d.rules(chain)).equals("Категория товара не определена"),"classification "+chain);
    }
    done("CATALOG_SQLITE_ATOMIC_HTTPS_ETAG_PENDING_CONSENT_PASS");
   }
  }catch(Throwable failure){done("CATALOG_RETURN_FAIL "+failure.getClass().getSimpleName()+": "+failure.getMessage());}
 }).start();}
}
