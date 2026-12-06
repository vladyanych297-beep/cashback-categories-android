package ru.local.lentacashback;

import android.app.Activity;
import android.widget.LinearLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

final class ImportStatusView {
    static void append(Activity activity, LinearLayout root, SyncJournal journal, JSONArray receipts, String categoriesChecked, Runnable retry) {
        AppUi.text(activity,root,"Итог обновления",20);
        LocalDate today=LocalDate.now();DateTimeFormatter date=DateTimeFormatter.ofPattern("dd.MM.yyyy");
        AppUi.text(activity,root,"Анализ: "+AnalysisWindow.start(today).format(date)+" — "+today.format(date)+" (90 дней)",14);
        if(!journal.text("attempt").isEmpty())AppUi.text(activity,root,"Последняя попытка: "+journal.text("attempt"),14);
        String state=journal.state();
        String result="never".equals(state)?"Полнота сохранённой истории ещё не проверена.":journal.running()?"Загрузка продолжается.":journal.complete()?"Списки покупок за период проверены полностью.":"Проверка истории не завершена для текущих 90 дней.";
        AppUi.text(activity,root,result,15);
        if(!journal.text("finished").isEmpty())AppUi.text(activity,root,"Завершение последней загрузки: "+journal.text("finished"),14);
        int active=0,missing=0;java.util.Set<String> days=new java.util.HashSet<>();
        for(int i=0;i<receipts.length();i++) {
            JSONObject row=receipts.optJSONObject(i);if(row==null)continue;
            try { LocalDate d=LocalDate.parse(row.optString("date"));if(d.isBefore(AnalysisWindow.start(today))||d.isAfter(today))continue; }
            catch(Exception invalid){continue;}
            active++;if(row.optBoolean("detailUnavailable")||row.optJSONArray("items")==null||row.optJSONArray("items").length()==0)missing++;else days.add(row.optString("date"));
        }
        AppUi.text(activity,root,"Сохранено за период: "+active+". Без товарной детализации: "+missing+".",14);
        if(!"never".equals(state)) {
            AppUi.text(activity,root,"Последний проход: найдено "+journal.count("found")+", прочитано "+journal.count("read")+", использовано проверенных "+journal.count("reused")+", недоступно "+journal.count("failed")+".",14);
            if(!journal.complete())AppUi.text(activity,root,"Не обработано из уже найденных: "+Math.max(0,journal.count("found")-journal.count("read")-journal.count("reused")-journal.count("failed"))+". Общее число может увеличиться после загрузки следующих страниц.",14);
        }
        if(!journal.text("error").isEmpty())AppUi.text(activity,root,journal.text("error"),14);
        String checked=journal.text("categories");if(checked.isEmpty())checked=categoriesChecked;
        AppUi.text(activity,root,checked.isEmpty()?"Категории ещё не проверялись.":"Категории проверены: "+checked,14);
        if(active>0 && (active-missing<3 || days.size()<3))AppUi.text(activity,root,"Мало истории для уверенного выбора: менее трёх чеков с товарами или трёх дней покупок. Это пересчёт известных покупок, а не прогноз.",14);
        if(!journal.running())AppUi.button(activity,root,journal.complete()?"Проверить новые чеки":"Повторить загрузку",retry);
    }
}
