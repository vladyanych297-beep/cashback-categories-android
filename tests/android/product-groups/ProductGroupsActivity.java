package ru.local.lentacashback;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ProductGroupsActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setRequestedOrientation(getIntent().getBooleanExtra("wide",false)?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        if (!getPackageName().equals("ru.esi.cashback.goodsfixture")) throw new IllegalStateException("Fixture only");
        try {
            LocalDate date = LocalDate.now().minusDays(1);
            JSONArray items = new JSONArray();
            items.put(new JSONObject().put("name","Молоко 3,2%").put("paid",100.10));
            items.put(new JSONObject().put("name","Молоко 2,5%").put("paid",80));
            items.put(new JSONObject().put("name","Сметана 20%").put("paid",90));
            items.put(new JSONObject().put("name","Шоколад молочный").put("paid",70));
            items.put(new JSONObject().put("name","ABC123").put("paid",10));
            JSONArray receipts = new JSONArray().put(new JSONObject().put("url","fixture-1").put("date",date.toString()).put("items",items));
            JSONArray categories = new JSONArray().put(new JSONObject().put("name","Кисломолочка"));
            ScrollView scroll = new ScrollView(this);
            LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(18,18,18,18); scroll.addView(body);setContentView(scroll);
            PurchaseStatisticsView.addEntry(this,body,getIntent().getBooleanExtra("magnit",true)?"Магнит":"Лента",
                receipts,categories,getSharedPreferences("goods_fixture",MODE_PRIVATE),date,date,null,"");
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
