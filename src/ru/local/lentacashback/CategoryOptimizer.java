package ru.local.lentacashback;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Exact maximum-coverage selection: each item earns the largest selected reward once. */
final class CategoryOptimizer {
    static final class Plan {
        final int[] selected;
        final long reward;
        Plan(int[] selected, long reward) { this.selected = selected; this.reward = reward; }
    }
    private final long[][] values;
    private final int[] candidates;
    private final int itemCount;
    private long best;
    private int[] bestSet = new int[0];

    static Plan solve(long[][] values, int limit) {
        if (limit <= 0 || values.length == 0) return new Plan(new int[0], 0);
        CategoryOptimizer search = new CategoryOptimizer(values);
        int slots = Math.min(limit, search.candidates.length);
        search.seed(slots);
        search.visit(0, slots, new long[search.itemCount], 0, new int[slots], 0);
        return new Plan(search.bestSet, search.best);
    }
    private CategoryOptimizer(long[][] rows) {
        values = rows; itemCount = rows.length == 0 ? 0 : rows[0].length;
        List<Integer> remaining = new ArrayList<>();
        for (int i=0;i<rows.length;i++) {
            if (rows[i].length != itemCount) throw new IllegalArgumentException("Mismatched item vectors");
            long sum=0; for(long value:rows[i]) { if(value<0) throw new IllegalArgumentException("Negative reward"); sum+=value; }
            if (sum == 0) continue;
            boolean dominated=false;
            for(int j=0;j<rows.length && !dominated;j++) if(i!=j && rows[j].length==itemCount) {
                boolean covers=true, strict=false;
                for(int p=0;p<itemCount;p++) { if(rows[j][p]<rows[i][p]) {covers=false;break;} if(rows[j][p]>rows[i][p])strict=true; }
                dominated=covers && (strict || j<i);
            }
            if(!dominated) remaining.add(i);
        }
        remaining.sort((a,b)-> { long sa=0,sb=0; for(long v:rows[a])sa+=v; for(long v:rows[b])sb+=v; int by=Long.compare(sb,sa); return by!=0?by:Integer.compare(a,b); });
        candidates=new int[remaining.size()]; for(int i=0;i<candidates.length;i++) candidates[i]=remaining.get(i);
    }
    private long gain(int category, long[] covered) {
        long total=0; for(int p=0;p<itemCount;p++) if(values[category][p]>covered[p]) total+=values[category][p]-covered[p]; return total;
    }
    private void seed(int limit) {
        long[] covered=new long[itemCount]; boolean[] used=new boolean[values.length]; int[] selected=new int[limit]; int count=0;
        while(count<limit) {
            int next=-1; long extra=0;
            for(int candidate:candidates) if(!used[candidate]) {long g=gain(candidate,covered);if(g>extra){extra=g;next=candidate;}}
            if(next<0)break;
            used[next]=true;selected[count++]=next;best+=extra;
            for(int p=0;p<itemCount;p++)covered[p]=Math.max(covered[p],values[next][p]);
        }
        bestSet=Arrays.copyOf(selected,count);
    }
    private void visit(int position, int slots, long[] covered, long total, int[] selected, int count) {
        if(total>best) {best=total;bestSet=Arrays.copyOf(selected,count);}
        if(slots==0 || position==candidates.length)return;
        long[] gains=new long[slots]; long[] possible=covered.clone();
        for(int i=position;i<candidates.length;i++) {
            int category=candidates[i];long extra=gain(category,covered);
            for(int j=0;j<slots;j++)if(extra>gains[j]){long old=gains[j];gains[j]=extra;extra=old;}
            for(int p=0;p<itemCount;p++)possible[p]=Math.max(possible[p],values[category][p]);
        }
        long bound=total, union=0;for(long g:gains)bound+=g;for(long v:possible)union+=v;
        if(Math.min(bound,union)<=best)return;
        int category=candidates[position];long extra=gain(category,covered);
        if(extra>0) {
            long[] next=covered.clone();for(int p=0;p<itemCount;p++)next[p]=Math.max(next[p],values[category][p]);
            selected[count]=category;visit(position+1,slots-1,next,total+extra,selected,count+1);
        }
        visit(position+1,slots,covered,total,selected,count);
    }
}
