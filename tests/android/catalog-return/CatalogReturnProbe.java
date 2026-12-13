package ru.local.lentacashback;
import android.app.Activity;
import android.os.Bundle;
import org.json.*;
import java.util.*;
public final class CatalogReturnProbe extends Activity {
 static void check(boolean value,String name) { if(!value)throw new AssertionError(name); }
 void done(String text) { android.util.Log.i("CatalogReturnProbe",text); runOnUiThread(()->{android.widget.TextView v=new android.widget.TextView(this);v.setText(text);setContentView(v);}); }
 static JSONObject snapshot(String chain,String name,String category) throws Exception {
  String host=chain.equals("magnit")?"magnit.ru":"lenta.com";
  return new JSONObject().put("schema",1).put("chain",chain).put("revision",String.join("",Collections.nCopies(64,"a")))
   .put("products",new JSONArray().put(new JSONObject().put("name",name).put("category",new JSONArray().put(category)).put("source_url","https://"+host+"/catalog/qa")));
 }
 @Override public void onCreate(Bundle state) {super.onCreate(state);new Thread(()->{
  try(CatalogDictionary d=new CatalogDictionary(this)) {
   String phase=getIntent().getStringExtra("phase");
   if("offline".equals(phase)) {
    String before=d.revision("magnit");int count=d.products("magnit").size();
    java.net.URL.setURLStreamHandlerFactory(protocol->"https".equals(protocol)?new java.net.URLStreamHandler(){
      @Override protected java.net.URLConnection openConnection(java.net.URL url) throws java.io.IOException {throw new java.io.IOException("Simulated offline fixture");}
    }:null);
    check(!d.download("magnit",true,null),"network failure reported");
    check(d.revision("magnit").equals(before)&&d.products("magnit").size()==count,"network failure retains cache");
    done("CATALOG_SIMULATED_NETWORK_FAILURE_CACHE_PASS");return;
   }
   if("read".equals(phase)) {
    check(d.products("magnit").size()==8879,"real official catalog persists");
    check(d.products("lenta").size()==1,"chain isolated fixture persists");
    done("CATALOG_RESTART_PASS");return;
   }
   d.replace("magnit",snapshot("magnit","Синтетический товар QA","Тестовый отдел"));
   d.replace("lenta",snapshot("lenta","Синтетический товар QA","Другой отдел"));
   check(!d.products("magnit").equals(d.products("lenta")),"chain isolation");
   String rev=d.revision("magnit");
   for(int mode=0;mode<5;mode++) {
    JSONObject bad=snapshot("magnit","Синтетический товар QA","Новый отдел");
    if(mode==0)bad.put("chain","lenta");
    if(mode==1)bad.getJSONArray("products").getJSONObject(0).put("source_url","https://evil.example/x");
    if(mode==2)bad.getJSONArray("products").getJSONObject(0).put("category",new JSONArray());
    if(mode==3)bad.getJSONArray("products").put(bad.getJSONArray("products").getJSONObject(0));
    if(mode==4)bad.getJSONArray("products").getJSONObject(0).put("name","  ");
    boolean rejected=false;try{d.replace("magnit",bad);}catch(Exception expected){rejected=true;}
    check(rejected&&d.revision("magnit").equals(rev)&&d.products("magnit").get(CatalogMerchandise.key("Синтетический товар QA")).equals("Тестовый отдел"),"invalid snapshot atomic "+mode);
   }
   try(CatalogReports reports=new CatalogReports(this)) {
    reports.getWritableDatabase().execSQL("UPDATE settings SET consent=1,prompted=1 WHERE id=1");
    check(!reports.enabled()&&!reports.prompted(),"renewed consent required");
    reports.consent(false);check(reports.prompted()&&!reports.enabled(),"decline preserved");
    reports.consent(true);
    for(String chain:new String[]{"auchan","lenta","perekrestok","pyaterochka"}) reports.enqueue(chain,CatalogReportingProbe.receipts("Синтетический товар QA"));
    check(reports.batch().products.length()==0,"unavailable chains not collected");
    reports.enqueue("magnit",CatalogReportingProbe.receipts("Неизвестный синтетический товар QA"));
    check(reports.batch().products.length()==1,"available chain queued");reports.consent(false);
   }
   check(d.download("magnit",true,null),"trusted HTTPS real download");
   check(d.products("magnit").size()==8879,"all official names downloaded");
   String real=d.revision("magnit");
   check(d.download("magnit",true,null)&&real.equals(d.revision("magnit")),"conditional HTTP304");
   check(d.download("auchan",true,null)&&d.products("auchan").isEmpty()&&d.status("auchan").contains("остановлены"),"unavailable chain stopped");
   check(d.products("lenta").size()==1,"download does not overwrite other chain");
   done("CATALOG_SQLITE_ATOMIC_HTTPS_ETAG_PENDING_CONSENT_PASS");
  }catch(Throwable failure){done("CATALOG_RETURN_FAIL "+failure.getClass().getSimpleName()+": "+failure.getMessage());}
 }).start(); }
}
