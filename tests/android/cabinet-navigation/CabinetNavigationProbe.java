package ru.esi.cashback.qa;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.webkit.WebView;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Isolated offline state checks; never touches a package with real accounts. */
public final class CabinetNavigationProbe extends Instrumentation {
    private Activity activity;
    private Class<?> owner;
    private Object get(String field) throws Exception {
        Field f=owner.getDeclaredField(field);f.setAccessible(true);return f.get(activity);
    }
    private void set(String field,Object value) throws Exception {
        Field f=owner.getDeclaredField(field);f.setAccessible(true);f.set(activity,value);
    }
    private Object invoke(Object target,Class<?> type,String name,Class<?>[] args,Object... values) throws Exception {
        Method m=type.getDeclaredMethod(name,args);m.setAccessible(true);return m.invoke(target,values);
    }
    private Object journal(String name,Class<?>[] args,Object... values) throws Exception {
        Object j=get("journal");return invoke(j,j.getClass(),name,args,values);
    }
    private void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private void scenario(String activityName) throws Exception {
        activity=startActivitySync(new Intent().setClassName(getTargetContext(),activityName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        owner=activity.getClass();
        while(true){try{owner.getDeclaredField("phase");break;}catch(NoSuchFieldException e){owner=owner.getSuperclass();}}
        final Throwable[] error={null};
        runOnMainSync(()->{try{
            ((WebView)get("web")).getSettings().setBlockNetworkLoads(true);
            journal("attempt",new Class<?>[0]);
            journal("begin",new Class<?>[0]);
            journal("found",new Class<?>[]{int.class},3);
            journal("finish",new Class<?>[]{boolean.class},true);
            invoke(activity,owner,"openLoginPage",new Class<?>[]{boolean.class},true);
            check((Boolean)journal("complete",new Class<?>[0]),"Manual cabinet opening changed completed sync");
            check("".equals(journal("text",new Class<?>[]{String.class},"error")),"Manual cabinet opening wrote login error");
            check(3==(Integer)journal("count",new Class<?>[]{String.class},"found"),"Receipt counters changed");
            check(!((TextView)get("status")).getText().toString().contains("Войдите"),"Manual opening falsely requests login");

            journal("begin",new Class<?>[0]);
            journal("interrupt",new Class<?>[]{String.class},"Existing read failure");
            invoke(activity,owner,"openLoginPage",new Class<?>[]{boolean.class},true);
            check("Existing read failure".equals(journal("text",new Class<?>[]{String.class},"error")),"Manual opening overwrote real failure");

            journal("begin",new Class<?>[0]);
            set("phase",Enum.valueOf((Class)get("phase").getClass(),"AUTH"));
            invoke(activity,owner,"openLoginPage",new Class<?>[]{boolean.class},true);
            check("partial".equals(journal("state",new Class<?>[0])),"Actual login requirement did not stop running sync");
            check("Для продолжения требуется вход в личный кабинет.".equals(journal("text",new Class<?>[]{String.class},"error")),"Actual login error lost");
            check(((TextView)get("status")).getText().toString().contains("Войдите"),"Missing real login guidance");
            ((Handler)get("handler")).removeCallbacks((Runnable)get("ticker"));
            activity.finish();
        }catch(Throwable e){error[0]=e;}});
        if(error[0]!=null)throw new AssertionError(activityName,error[0]);
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            if(!"ru.esi.cashback.cabinetfixture".equals(getTargetContext().getPackageName()))
                throw new IllegalStateException("Only isolated offline fixture is allowed");
            scenario("ru.local.lentacashback.MagnitActivity");
            scenario("ru.local.lentacashback.LentaActivity");
            result.putString("stream","PASS: both activities preserve completed/partial journals on manual navigation; real auth failure still interrupts.");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable e){result.putString("stream","FAIL: "+e+" "+e.getCause());finish(Activity.RESULT_CANCELED,result);}
    }
}
