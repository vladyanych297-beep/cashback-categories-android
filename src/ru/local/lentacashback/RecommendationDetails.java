package ru.local.lentacashback;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

final class RecommendationDetails {
    private static String money(double amount) { return String.format(new Locale("ru","RU"),"%,.2f ₽",amount); }
    static void add(Activity activity, LinearLayout parent, RecommendationEngine.Recommendation row,
                    List<RecommendationEngine.Recommendation> plan, JSONArray receipts, JSONArray categories, int slots) {
        AppUi.button(activity,parent,"Почему «"+row.name+"»?",()->show(activity,row,plan,receipts,categories,slots));
    }
    private static void show(Activity activity, RecommendationEngine.Recommendation row,
                             List<RecommendationEngine.Recommendation> plan, JSONArray receipts, JSONArray categories, int slots) {
        JSONObject category=null;for(int c=0;c<categories.length();c++)if(categories.optJSONObject(c)!=null && row.name.equals(categories.optJSONObject(c).optString("name")))category=categories.optJSONObject(c);
        if(category==null)return;
        Map<String,Double> products=new TreeMap<>();int checks=0;java.util.Set<String> days=new java.util.HashSet<>();
        for(int r=0;r<receipts.length();r++) {
            JSONObject receipt=receipts.optJSONObject(r);if(receipt==null)continue;
            try{LocalDate d=LocalDate.parse(receipt.optString("date"));if(d.isBefore(AnalysisWindow.start(LocalDate.now()))||d.isAfter(LocalDate.now()))continue;}
            catch(Exception invalid){continue;}
            JSONArray items=receipt.optJSONArray("items");boolean matched=false;
            if(items!=null)for(int p=0;p<items.length();p++) {
                JSONObject item=items.optJSONObject(p);if(!RecommendationEngine.eligible(category,item))continue;
                String name=item.optString("catalogName",item.optString("name"));products.put(name,products.getOrDefault(name,0.0)+Math.round(item.optDouble("paid")*100)/100.0);matched=true;
            }
            if(matched){checks++;days.add(receipt.optString("date"));}
        }
        StringBuilder text=new StringBuilder("Категория входит в набор с наибольшей расчётной выгодой для доступных "+slots+" мест. Сравниваются наборы целиком, с учётом пересечений и лимитов. Базовый кэшбэк участвует наравне с остальными категориями.\n\n");
        text.append("Ставка: ").append(row.rate).append("%. Подходящие покупки: ").append(money(row.spend)).append(". Позиций: ").append(row.items).append("; чеков: ").append(checks).append("; дней покупок: ").append(days.size()).append(".\n");
        text.append("Если выбрать только эту категорию: ").append(money(row.score)).append(". Вклад в рекомендованный набор: ").append(money(row.contribution)).append(". Пересекающийся товар не приносит двойной выгоды.\n\nПокупки, повлиявшие на выбор:\n");
        List<Map.Entry<String,Double>> examples=new ArrayList<>(products.entrySet());examples.sort((a,b)->Double.compare(b.getValue(),a.getValue()));
        for(int i=0;i<Math.min(8,examples.size());i++)text.append("• ").append(examples.get(i).getKey()).append(" — ").append(money(examples.get(i).getValue())).append('\n');
        if(examples.size()>8)text.append("Ещё наименований: ").append(examples.size()-8).append(". Полный список — в отчёте.\n");
        boolean[] selected=new boolean[plan.size()];int index=-1;
        for(int i=0;i<plan.size();i++){selected[i]=plan.get(i).recommended;if(plan.get(i)==row)index=i;}
        double total=RecommendationEngine.selectedReward(plan,selected);
        List<String> alternatives=new ArrayList<>();List<double[]> comparisons=new ArrayList<>();
        java.util.Set<String> offered = new java.util.HashSet<>();
        offered.add(CashbackRules.categoryKey(row.name));
        for (int i=0;i<plan.size();i++) if(selected[i]) offered.add(CashbackRules.categoryKey(plan.get(i).name));
        for(int i=0;i<plan.size();i++)if(!selected[i] && plan.get(i).items>0 && index>=0
                && offered.add(CashbackRules.categoryKey(plan.get(i).name))) {
            boolean[] replaced=selected.clone();replaced[index]=false;replaced[i]=true;
            comparisons.add(new double[]{i,RecommendationEngine.selectedReward(plan,replaced)});
        }
        comparisons.sort((a,b)->Double.compare(b[1],a[1]));
        for(int i=0;i<Math.min(3,comparisons.size());i++){
            double[] value=comparisons.get(i);alternatives.add("• Вместо неё «"+plan.get((int)value[0]).name+"»: весь набор "+money(value[1])+", на "+money(Math.max(0,total-value[1]))+" меньше.");
        }
        if(!alternatives.isEmpty())text.append("\nСравнение замен при том же числе мест (текущий набор ").append(money(total)).append("):\n").append(String.join("\n",alternatives)).append('\n');
        if(checks<3||days.size()<3)text.append("\nМало истории: менее трёх подходящих чеков или трёх дней покупок. Рекомендация может сильно зависеть от одной покупки.\n");
        if(category.optDouble("capPerReceipt")>0)text.append("\nЛимит на каждую категорию в одном чеке: ").append(money(category.optDouble("capPerReceipt"))).append(". Лимит учтён в сравнении наборов.\n");
        if(!category.optString("terms").isEmpty())text.append('\n').append(category.optString("terms")).append('\n');
        boolean uncertain=false;for(RecommendationEngine.Recommendation candidate:plan)uncertain|=candidate.upperBound;
        text.append(uncertain?"\nПоказана верхняя оценка: по чекам нельзя проверить все исключения и скидки. Фактическое начисление может быть ниже.":"\nВсе суммы — приблизительный пересчёт истории по текущим условиям, а не обещание начисления.");
        text.append("\nПланируемые покупки не учитывались. Товары сопоставляются по названиям; фактические правила определяет магазин.");
        ScrollView scroll=new ScrollView(activity);TextView content=new TextView(activity);content.setText(text);content.setTextSize(15);content.setTextIsSelectable(true);int pad=AppUi.dp(activity,18);content.setPadding(pad,pad,pad,pad);scroll.addView(content);
        new AlertDialog.Builder(activity).setTitle("Почему «"+row.name+"»?").setView(scroll).setPositiveButton("Понятно",null).show();
    }
}
