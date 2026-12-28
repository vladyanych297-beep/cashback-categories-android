package ru.esi.cashback.qa;
import android.app.Instrumentation;
import android.app.Activity;
import android.os.Bundle;
import android.content.SharedPreferences;
import org.json.*;

/** Regression checks for a named disposable emulator; never run against a real user's accounts. */
public final class SyncFeaturesProbe extends Instrumentation {
    private static Object call(Object target,String name,Class<?>[] types,Object... values)throws Exception {
        java.lang.reflect.Method method=target.getClass().getDeclaredMethod(name,types);method.setAccessible(true);return method.invoke(target,values);
    }
    private void journalTest()throws Exception {
        if(!android.os.Build.MODEL.toLowerCase().contains("sdk"))throw new IllegalStateException("Only disposable QA emulator");
        android.content.Context context=getTargetContext();String name="qa_sync_journal_test";
        SharedPreferences preferences=context.getSharedPreferences(name,0);preferences.edit().clear().commit();
        try {
            Class<?> type=Class.forName("ru.local.lentacashback.SyncJournal",true,context.getClassLoader());
            java.lang.reflect.Constructor<?> constructor=type.getDeclaredConstructor(SharedPreferences.class,String.class,int.class);constructor.setAccessible(true);
            Object journal=constructor.newInstance(preferences,"",2);Class<?>[] none={};
            call(journal,"attempt",none);call(journal,"begin",none);call(journal,"found",new Class[]{int.class},2);
            JSONObject source=new JSONObject().put("url","source:unique").put("date",java.time.LocalDate.now().toString()).put("paid",100);
            JSONObject receipt=new JSONObject().put("url","receipt:123").put("date",java.time.LocalDate.now().toString()).put("paid",100).put("items",new JSONArray("[{name:'Молоко',paid:100}]"));
            JSONArray receipts=new JSONArray().put(receipt);Class<?>[] read={JSONObject.class,JSONObject.class},reuse={JSONObject.class,JSONArray.class};
            call(journal,"read",read,source,receipt);
            journal=constructor.newInstance(preferences,"",2);
            if(!(Boolean)call(journal,"reusable",reuse,source,receipts))throw new AssertionError("Checkpoint lost after recreation");
            JSONObject changed=new JSONObject(source.toString()).put("paid",101);
            if((Boolean)call(journal,"reusable",reuse,changed,receipts))throw new AssertionError("Changed summary reused");
            JSONArray altered=new JSONArray().put(new JSONObject(receipt.toString()).put("paid",101));
            if((Boolean)call(journal,"reusable",reuse,source,altered))throw new AssertionError("Modified stored receipt reused");
            changed=new JSONObject(source.toString()).put("cacheable",false);
            if((Boolean)call(journal,"reusable",reuse,changed,receipts))throw new AssertionError("Ambiguous source reused");
            Object upgraded=constructor.newInstance(preferences,"",3);
            if((Boolean)call(upgraded,"reusable",reuse,source,receipts))throw new AssertionError("Old parser checkpoint reused");
            JSONObject oldSource=new JSONObject().put("url","source:old").put("fingerprint","verified old date and total");
            JSONObject oldReceipt=new JSONObject(receipt.toString()).put("url","receipt:old").put("date",java.time.LocalDate.now().minusDays(100).toString());
            call(journal,"read",read,oldSource,oldReceipt);
            if(!(Boolean)call(journal,"reusable",reuse,oldSource,new JSONArray()))throw new AssertionError("Verified out-of-window receipt fetched again");
            if((Boolean)call(journal,"reusable",reuse,new JSONObject(oldSource.toString()).put("fingerprint","changed total"),new JSONArray()))throw new AssertionError("Changed excluded receipt reused");
            call(journal,"failed",none);call(journal,"finish",new Class[]{boolean.class},false);call(journal,"categoriesChecked",none);
            if((Boolean)call(journal,"complete",none))throw new AssertionError("Category refresh hid an incomplete history");
            call(journal,"begin",none);call(journal,"recover",none);
            if(!"partial".equals(call(journal,"state",none)))throw new AssertionError("Interrupted import not recovered");
            call(journal,"finish",new Class[]{boolean.class},true);
            if(!(Boolean)call(journal,"complete",none))throw new AssertionError("Completed import not recorded");
            call(journal,"begin",none);
            call(journal,"found",new Class[]{int.class},1);
            call(journal,"read",read,source,receipt);
            JSONArray mixed=new JSONArray().put(receipt).put(new JSONObject(receipt.toString()).put("url","another")).put(receipt);
            Class<?>[] reconcile={JSONArray.class,String.class};
            JSONArray actual=(JSONArray)call(journal,"reconcile",reconcile,mixed,"receipts");
            if(actual.length()!=1 || !"receipt:123".equals(actual.getJSONObject(0).getString("url")))throw new AssertionError("Stale receipt");
            call(journal,"begin",none); call(journal,"failed",none);
            if(call(journal,"reconcile",reconcile,mixed,"receipts")!=mixed)throw new AssertionError("Partial import replaced history");
        } finally {preferences.edit().clear().commit();context.deleteSharedPreferences(name);}
    }
    private void httpAuthTest()throws Exception {
        if(!android.os.Build.MODEL.toLowerCase().contains("sdk"))throw new IllegalStateException("Only disposable QA emulator");
        for(String name:new String[]{"AuchanActivity","LentaActivity","MagnitActivity","PyaterochkaActivity"}) {
            Activity activity=startActivitySync(new android.content.Intent().setClassName(getTargetContext(),"ru.local.lentacashback."+name).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            Class<?> owner=name.equals("LentaActivity")?activity.getClass():activity.getClass().getSuperclass();
            java.lang.reflect.Field phase=owner.getDeclaredField("phase"),web=owner.getDeclaredField("web"),status=owner.getDeclaredField("status"),jf=owner.getDeclaredField("journal");
            for(java.lang.reflect.Field f:new java.lang.reflect.Field[]{phase,web,status,jf})f.setAccessible(true);
            Object auth=java.lang.Enum.valueOf((Class)phase.getType(),"AUTH"),history=java.lang.Enum.valueOf((Class)phase.getType(),"HISTORY");
            android.webkit.WebResourceRequest request=new android.webkit.WebResourceRequest(){public android.net.Uri getUrl(){return android.net.Uri.parse("https://example.test/protected");}public boolean isForMainFrame(){return true;}public boolean isRedirect(){return false;}public boolean hasGesture(){return false;}public String getMethod(){return "GET";}public java.util.Map<String,String> getRequestHeaders(){return java.util.Collections.emptyMap();}};
            runOnMainSync(()->{try{
                android.webkit.WebView browser=(android.webkit.WebView)web.get(activity);
                phase.set(activity,auth);
                browser.getWebViewClient().onReceivedHttpError(browser,request,new android.webkit.WebResourceResponse("text/plain","UTF-8",401,"Unauthorized",java.util.Collections.emptyMap(),new java.io.ByteArrayInputStream(new byte[0])));
                java.lang.reflect.Field polls=owner.getDeclaredField("unauthorizedPolls");polls.setAccessible(true);
                if(polls.getInt(activity)<=0)throw new AssertionError(name+" did not defer transient 401");
                polls.setInt(activity,13);java.lang.reflect.Method tick=owner.getDeclaredMethod("tick");tick.setAccessible(true);
                if(name.equals("LentaActivity")){
                    for(int attempt=0;attempt<4;attempt++)call(activity,"verifyLogin",new Class[]{boolean.class},true);
                    if(!"AUTH".equals(String.valueOf(phase.get(activity))))throw new AssertionError("Lenta skipped session recheck");
                    for(int attempt=0;attempt<4;attempt++)call(activity,"verifyLogin",new Class[]{boolean.class},true);
                } else tick.invoke(activity);
                if(!"IDLE".equals(String.valueOf(phase.get(activity)))||!((android.widget.TextView)status.get(activity)).getText().toString().contains("Войдите"))throw new AssertionError(name+" did not open login after bounded 401 recovery");
                if(name.equals("LentaActivity")){
                    java.lang.reflect.Field retries=owner.getDeclaredField("historyReloads"),count=owner.getDeclaredField("receiptCount");
                    retries.setAccessible(true);count.setAccessible(true);
                    retries.setInt(activity,2); count.setInt(activity,10);
                    call(activity,"advanceReceipt",new Class[]{boolean.class},false);
                    if(retries.getInt(activity)!=0)throw new AssertionError("Lenta retries leaked across receipts");
                }
                Object journal=jf.get(activity);call(journal,"begin",new Class[]{});phase.set(activity,history);
                browser.getWebViewClient().onReceivedHttpError(browser,request,new android.webkit.WebResourceResponse("text/plain","UTF-8",500,"Error",java.util.Collections.emptyMap(),new java.io.ByteArrayInputStream(new byte[0])));
                if(!"partial".equals(call(journal,"state",new Class[]{})))throw new AssertionError(name+" did not preserve incomplete state on HTTP500");
                call(journal,"finish",new Class[]{boolean.class},true);
                ((android.widget.TextView)status.get(activity)).setText("Готово: проверенные данные");
                browser.getWebViewClient().onReceivedHttpError(browser,request,new android.webkit.WebResourceResponse("text/plain","UTF-8",401,"Unauthorized",java.util.Collections.emptyMap(),new java.io.ByteArrayInputStream(new byte[0])));
                browser.getWebViewClient().onReceivedError(browser,request,null);
                if(!((android.widget.TextView)status.get(activity)).getText().toString().startsWith("Готово:"))throw new AssertionError(name+" background response overwrote completed import");
                phase.set(activity,java.lang.Enum.valueOf((Class)phase.getType(),"CHECK_SAVED"));
                browser.getWebViewClient().onReceivedHttpError(browser,request,new android.webkit.WebResourceResponse("text/plain","UTF-8",401,"Unauthorized",java.util.Collections.emptyMap(),new java.io.ByteArrayInputStream(new byte[0])));
                polls.setInt(activity,13);tick.invoke(activity);
                if(!((android.widget.TextView)status.get(activity)).getText().toString().contains("Сохранение не подтверждено"))throw new AssertionError(name+" ignored pending save authentication failure");
                activity.finish();
            }catch(Exception e){throw new RuntimeException(e);}});
        }
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try {
            if(!"ru.esi.cashback.free".equals(getTargetContext().getPackageName()))throw new IllegalStateException("Unexpected target");
            journalTest();httpAuthTest();
            result.putString("stream","PASS: durable imports, identity validation, 90-day exclusions, HTTP recovery, background-error isolation and pending-save protection.");
            finish(Activity.RESULT_OK,result);
        } catch(Throwable error){result.putString("stream","FAIL: "+error);finish(Activity.RESULT_CANCELED,result);}
    }
}
