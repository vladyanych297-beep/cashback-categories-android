package ru.local.lentacashback;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.time.LocalDate;

public final class RecommendationEngine {
    private RecommendationEngine() {}

    public static final class Recommendation {
        public final String name;
        public final double rate;
        public final double spend;
        public final int items;
        public final double score;
        public final double contribution;
        public final boolean recommended;
        public final boolean upperBound;
        final long[] rewards;
        final ReceiptRewardModel model;
        final int sourceIndex;

        Recommendation(String name, double rate, double spend, int items, long[] rewards, boolean recommended, boolean upperBound, double contribution, ReceiptRewardModel model, int sourceIndex) {
            this.name = name;
            this.rate = rate;
            this.spend = spend;
            this.items = items;
            long total=0;for(long value:rewards)total+=value;
            if(model!=null)total=model.individual[sourceIndex];
            this.score = total / 1000000.0;
            this.rewards = rewards;
            this.recommended = recommended;
            this.upperBound = upperBound;
            this.contribution = contribution;
            this.model=model;this.sourceIndex=sourceIndex;
        }
    }

    public static boolean matches(String category, String product) {
        return ProductMatcher.matches(category, product);
    }

    static boolean eligible(JSONObject category, JSONObject item) {
        if(item==null || !item.optBoolean("cashbackEligible",true) || item.optDouble("paid",0)<=0)return false;
        boolean base=category.optBoolean("base",CashbackRules.isBase(category.optString("name")));
        if(!base && !matches(category.optString("name"),item.optString("catalogName",item.optString("name"))))return false;
        boolean excludes=base || (category.has("allowsDiscounted") && !category.optBoolean("allowsDiscounted"));
        return !excludes || !item.optBoolean("discounted",false);
    }

    public static List<Recommendation> rank(JSONArray receipts, JSONArray categories) {
        return rankSince(receipts, categories, AnalysisWindow.start(LocalDate.now()));
    }

    public static List<Recommendation> rankMonths(JSONArray receipts, JSONArray categories, int months) {
        LocalDate cutoff=LocalDate.now().minusMonths(months), earliest=AnalysisWindow.start(LocalDate.now());
        return rankSince(receipts, categories, cutoff.isBefore(earliest)?earliest:cutoff);
    }

    private static List<Recommendation> rankSince(JSONArray receipts, JSONArray categories, LocalDate cutoff) {
        return rankBetween(receipts, categories, cutoff, LocalDate.now());
    }

    public static List<Recommendation> rankBetween(JSONArray receipts, JSONArray categories, LocalDate cutoff, LocalDate end) {
        return rankBetween(receipts, categories, cutoff, end, 5);
    }

    static double selectedReward(List<Recommendation> rows, boolean[] selected) {
        if(!rows.isEmpty() && rows.get(0).model!=null) {
            int count=0;for(boolean value:selected)if(value)count++;
            int[] indices=new int[count];int next=0;
            for(int i=0;i<selected.length;i++)if(selected[i])indices[next++]=rows.get(i).sourceIndex;
            return rows.get(0).model.allocate(indices).reward/1000000.0;
        }
        int size=rows.isEmpty()?0:rows.get(0).rewards.length;long result=0;
        for(int p=0;p<size;p++) {long best=0;for(int c=0;c<rows.size();c++)if(selected[c])best=Math.max(best,rows.get(c).rewards[p]);result+=best;}
        return result/1000000.0;
    }

    public static List<Recommendation> rankBetween(JSONArray receipts, JSONArray categories, LocalDate cutoff, LocalDate end, int limit) {
        List<Recommendation> result = new ArrayList<>();
        List<JSONObject> products=new ArrayList<>();
        List<Integer> receiptIds=new ArrayList<>();
        for(int r=0;r<receipts.length();r++) {
            JSONObject receipt=receipts.optJSONObject(r);if(receipt==null)continue;
            try {LocalDate date=LocalDate.parse(receipt.optString("date"));if(date.isBefore(cutoff)||date.isAfter(end))continue;}
            catch(Exception invalid){continue;}
            JSONArray items=receipt.optJSONArray("items");
            if(items!=null)for(int p=0;p<items.length();p++){JSONObject item=items.optJSONObject(p);if(item!=null && item.optDouble("paid",0)>0){products.add(item);receiptIds.add(r);}}
        }
        long[][] rewards=new long[categories.length()][products.size()];
        double[] spending=new double[categories.length()];int[] counts=new int[categories.length()];boolean[] upper=new boolean[categories.length()];
        long[] caps=new long[categories.length()];boolean hasCaps=false;
        for (int c = 0; c < categories.length(); c++) {
            JSONObject category = categories.optJSONObject(c);
            if (category == null) continue;
            String name = category.optString("name");
            double rate = category.optDouble("rate", 0);
            if (name.isEmpty() || rate <= 0 || rate>100) continue;
            double cap=category.optDouble("capPerReceipt",0);
            if(cap>0 && Double.isFinite(cap)){caps[c]=Math.round(cap*1000000);hasCaps=true;}
            boolean base=category.optBoolean("base",CashbackRules.isBase(name));
            for(int p=0;p<products.size();p++) {
                JSONObject item=products.get(p);
                if(!eligible(category,item))continue;
                if(category.optBoolean("eligibilityUnverified",false))upper[c]=true;
                boolean excludesDiscounts=base || (category.has("allowsDiscounted") && !category.optBoolean("allowsDiscounted"));
                if(excludesDiscounts && item.optBoolean("discounted",false))continue;
                if(excludesDiscounts && !item.has("discounted"))upper[c]=true;
                long cents=Math.round(item.optDouble("paid",0)*100);
                rewards[c][p]=cents*Math.round(rate*100);
                spending[c]+=cents/100.0;counts[c]++;
            }
        }
        int[] groups=new int[receiptIds.size()];for(int i=0;i<groups.length;i++)groups[i]=receiptIds.get(i);
        ReceiptRewardModel model=hasCaps?new ReceiptRewardModel(rewards,groups,caps):null;
        CategoryOptimizer.Plan plan=model!=null && model.binding?CappedCategoryOptimizer.solve(model,limit):CategoryOptimizer.solve(rewards,limit);
        boolean[] chosen=new boolean[categories.length()];for(int id:plan.selected)chosen[id]=true;
        long[] contribution=new long[categories.length()];
        if(model!=null)contribution=model.allocate(plan.selected).contribution;
        else for(int p=0;p<products.size();p++) {
            int winner=-1;long best=0;
            for(int id:plan.selected)if(rewards[id][p]>best || (best>0 && rewards[id][p]==best && categories.optJSONObject(winner).optBoolean("base",CashbackRules.isBase(categories.optJSONObject(winner).optString("name"))))) {best=rewards[id][p];winner=id;}
            if(winner>=0)contribution[winner]+=best;
        }
        for(int c=0;c<categories.length();c++) {
            JSONObject category=categories.optJSONObject(c);if(category==null || category.optString("name").isEmpty() || category.optDouble("rate")<=0 || category.optDouble("rate")>100)continue;
            result.add(new Recommendation(category.optString("name"),category.optDouble("rate"),spending[c],counts[c],rewards[c],chosen[c] && contribution[c]>0,upper[c],contribution[c]/1000000.0,model,c));
        }
        Collections.sort(result, new Comparator<Recommendation>() {
            @Override public int compare(Recommendation a, Recommendation b) {
                if(a.recommended!=b.recommended)return a.recommended?-1:1;
                int by=Double.compare(b.score,a.score);return by!=0?by:a.name.compareTo(b.name);
            }
        });
        return result;
    }
}
