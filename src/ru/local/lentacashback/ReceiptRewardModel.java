package ru.local.lentacashback;

import java.util.ArrayList;
import java.util.List;

/** One highest-rate reward per product, then one category cap per receipt. */
final class ReceiptRewardModel {
    final long[][] rewards;
    final long[] individual;
    private final long[] caps;
    private final int[][] groups;
    final boolean binding;

    static final class Allocation {
        final long reward;
        final long[] contribution;
        Allocation(long[] contribution) {
            this.contribution=contribution;
            long sum=0;for(long value:contribution)sum+=value;reward=sum;
        }
    }

    ReceiptRewardModel(long[][] rewards,int[] receiptIds,long[] caps) {
        this.rewards=rewards;this.caps=caps;
        if(rewards.length!=caps.length)throw new IllegalArgumentException("Reward dimensions");
        java.util.Map<Integer,List<Integer>> indexed=new java.util.LinkedHashMap<>();
        for(int p=0;p<receiptIds.length;p++)indexed.computeIfAbsent(receiptIds[p],id->new ArrayList<>()).add(p);
        groups=new int[indexed.size()][];int g=0;
        for(List<Integer> group:indexed.values()){groups[g]=new int[group.size()];for(int i=0;i<group.size();i++)groups[g][i]=group.get(i);g++;}
        individual=new long[rewards.length];boolean limited=false;
        for(int c=0;c<rewards.length;c++) {
            if(rewards[c].length!=receiptIds.length)throw new IllegalArgumentException("Reward dimensions");
            for(int[] group:groups) {
                long total=0;for(int p:group){if(rewards[c][p]<0)throw new IllegalArgumentException("Negative reward");total+=rewards[c][p];}
                if(caps[c]>0 && total>caps[c])limited=true;
                individual[c]+=caps[c]>0?Math.min(total,caps[c]):total;
            }
        }
        binding=limited;
    }

    Allocation allocate(int[] selected) {
        long[] result=new long[rewards.length];
        for(int[] group:groups) {
            long[] receipt=new long[rewards.length];
            for(int p:group) {
                int winner=-1;long best=0;
                for(int c:selected) {
                    if(rewards[c][p]>best || (rewards[c][p]>0 && rewards[c][p]==best && c<winner)){winner=c;best=rewards[c][p];}
                }
                if(winner>=0)receipt[winner]+=best;
            }
            for(int c:selected)result[c]+=caps[c]>0?Math.min(receipt[c],caps[c]):receipt[c];
        }
        return new Allocation(result);
    }
}
