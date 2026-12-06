package ru.local.lentacashback;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Exact subset search with highest-rate product assignment and per-receipt caps. */
final class CappedCategoryOptimizer {
    private final ReceiptRewardModel model;
    private final Integer[] candidates;
    private int[] best=new int[0];
    private long bestReward;

    private CappedCategoryOptimizer(ReceiptRewardModel model) {
        this.model=model;
        List<Integer> positive=new ArrayList<>();for(int c=0;c<model.individual.length;c++)if(model.individual[c]>0)positive.add(c);
        candidates=positive.toArray(new Integer[0]);
        Arrays.sort(candidates,Comparator.<Integer>comparingLong(c->model.individual[c]).reversed().thenComparingInt(c->c));
    }
    static CategoryOptimizer.Plan solve(ReceiptRewardModel model,int limit) {
        CappedCategoryOptimizer search=new CappedCategoryOptimizer(model);
        int count=Math.min(Math.max(0,limit),search.candidates.length);
        if(count==0)return new CategoryOptimizer.Plan(new int[0],0);
        int[] selected=new int[count];for(int i=0;i<count;i++)selected[i]=search.candidates[i];
        for(int i=1;i<=count;i++)search.consider(Arrays.copyOf(selected,i));
        search.search(0,0,selected,0);
        return new CategoryOptimizer.Plan(search.best,search.bestReward);
    }
    private void consider(int[] selected) {
        long reward=model.allocate(selected).reward;
        if(reward>bestReward){bestReward=reward;best=selected.clone();}
    }
    private void search(int start,int depth,int[] selected,long independent) {
        if(depth>0)consider(Arrays.copyOf(selected,depth));
        int remaining=selected.length-depth;
        if(remaining==0 || start>=candidates.length)return;
        remaining=Math.min(remaining,candidates.length-start);
        long bound=independent;for(int i=0;i<remaining;i++)bound+=model.individual[candidates[start+i]];
        if(bound<=bestReward)return;
        for(int i=start;i<candidates.length;i++){
            selected[depth]=candidates[i];search(i+1,depth+1,selected,independent+model.individual[candidates[i]]);
        }
    }
}
