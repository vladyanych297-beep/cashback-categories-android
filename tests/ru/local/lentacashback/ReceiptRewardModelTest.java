package ru.local.lentacashback;

import java.util.Random;

public final class ReceiptRewardModelTest {
    public static void main(String[] args) {
        ReceiptRewardModel oneReceipt=new ReceiptRewardModel(new long[][]{{200000000,200000000}},new int[]{0,0},new long[]{300000000});
        check(oneReceipt.allocate(new int[]{0}).reward==300000000,"receipt cap applies to the combined category amount");
        ReceiptRewardModel separate=new ReceiptRewardModel(new long[][]{{200000000,200000000}},new int[]{0,1},new long[]{300000000});
        check(separate.allocate(new int[]{0}).reward==400000000,"cap restarts on each receipt");
        ReceiptRewardModel overlap=new ReceiptRewardModel(new long[][]{{500000000},{400000000}},new int[]{0},new long[]{300000000,300000000});
        check(overlap.allocate(new int[]{0,1}).reward==300000000,"one product is never split across two category caps");
        ReceiptRewardModel reversed=new ReceiptRewardModel(new long[][]{{400000000},{350000000}},new int[]{0},new long[]{300000000,0});
        CategoryOptimizer.Plan plan=CappedCategoryOptimizer.solve(reversed,1);
        check(plan.reward==350000000 && plan.selected[0]==1,"cap changes the best category");
        ReceiptRewardModel notMonotone=new ReceiptRewardModel(new long[][]{{400000000},{300000000}},new int[]{0},new long[]{100000000,200000000});
        plan=CappedCategoryOptimizer.solve(notMonotone,2);
        check(plan.reward==200000000 && plan.selected.length==1 && plan.selected[0]==1,"adding a higher-rate capped match can reduce the result");
        Random random=new Random(297);
        for(int iteration=0;iteration<250;iteration++) {
            int n=2+random.nextInt(6),p=1+random.nextInt(7),slots=1+random.nextInt(4);
            long[][] rewards=new long[n][p];long[] caps=new long[n];int[] groups=new int[p];
            for(int i=0;i<p;i++)groups[i]=i%2;
            for(int c=0;c<n;c++){caps[c]=random.nextBoolean()?1+random.nextInt(15):0;for(int i=0;i<p;i++)rewards[c][i]=random.nextInt(12);}
            ReceiptRewardModel model=new ReceiptRewardModel(rewards,groups,caps);
            long best=0;
            for(int mask=1;mask<(1<<n);mask++) {
                if(Integer.bitCount(mask)>slots)continue;
                long[][] collected=new long[2][n];
                for(int i=0;i<p;i++) {
                    int chosen=-1;
                    for(int c=0;c<n;c++)if((mask&(1<<c))!=0 && rewards[c][i]>0 && (chosen<0 || rewards[c][i]>rewards[chosen][i]))chosen=c;
                    if(chosen>=0)collected[groups[i]][chosen]+=rewards[chosen][i];
                }
                long total=0;for(int g=0;g<2;g++)for(int c=0;c<n;c++)total+=caps[c]>0?Math.min(caps[c],collected[g][c]):collected[g][c];
                best=Math.max(best,total);
            }
            plan=CappedCategoryOptimizer.solve(model,slots);
            check(plan.reward==best && plan.selected.length<=slots,"exhaustive capped subset comparison "+iteration);
            check(model.allocate(plan.selected).reward==plan.reward,"confirmation total matches the optimized set");
        }
        check(CappedCategoryOptimizer.solve(oneReceipt,0).selected.length==0,"zero slots");
        System.out.println("PASS: per-receipt caps, no product splitting, changed rankings and 250 exhaustive capped set comparisons.");
    }
    private static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
}
