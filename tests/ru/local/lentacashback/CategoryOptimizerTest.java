package ru.local.lentacashback;
import java.util.Random;

public final class CategoryOptimizerTest {
    public static void main(String[] args) {
        long[][] overlap={{10,10,0,0},{10,0,9,0},{0,10,0,9}};
        check(CategoryOptimizer.solve(overlap,2).reward==38,"Greedy sorting missed the best combination");
        check(CategoryOptimizer.solve(new long[][]{{2,2,2},{0,0,30}},1).reward==30,"Base cashback was forced despite a more valuable category");
        long[][] base=new long[2][100];for(int i=0;i<100;i++)base[0][i]=2;base[1][0]=30;
        check(CategoryOptimizer.solve(base,1).reward==200,"Base cashback omitted from comparison");
        check(CategoryOptimizer.solve(base,2).reward==228,"Base cashback stacked with a selected category");
        check(CategoryOptimizer.solve(new long[][]{{10,0},{10,0},{5,0},{0,0}},4).selected.length==1,"Redundant categories waste slots");
        check(CategoryOptimizer.solve(new long[][]{{1}},0).reward==0,"Zero selection limit ignored");
        Random random=new Random(73);
        for(int run=0;run<300;run++) {
            int n=1+random.nextInt(9),m=1+random.nextInt(8),limit=1+random.nextInt(5);
            long[][] rows=new long[n][m];for(long[] row:rows)for(int p=0;p<m;p++)row[p]=random.nextInt(4)==0?random.nextInt(30):0;
            long brute=0;
            for(int mask=0;mask<(1<<n);mask++)if(Integer.bitCount(mask)<=limit){long sum=0;for(int p=0;p<m;p++){long best=0;for(int c=0;c<n;c++)if((mask&(1<<c))!=0)best=Math.max(best,rows[c][p]);sum+=best;}brute=Math.max(brute,sum);}
            CategoryOptimizer.Plan plan=CategoryOptimizer.solve(rows,limit);
            check(plan.reward==brute && plan.selected.length<=limit,"Exact search disagrees with exhaustive comparison");
        }
        long[][] large=new long[35][140];for(int c=0;c<35;c++)for(int p=4*c;p<4*c+4;p++)large[c][p]=c+1;
        check(CategoryOptimizer.solve(large,10).selected.length==10,"Premium selection limit not supported");
        check(CashbackRules.isBase("Базовый кешбэк") && CashbackRules.isBase("Базовый кэшбек") && CashbackRules.isBase("2% за все покупки"),"Base names not recognized");
        check(!CashbackRules.isBase("Кисломолочка"),"Specific category mistaken for base");
        System.out.println("PASS: exact category-set optimization, overlap, base cashback alternatives, limits, dominance and 300 exhaustive comparisons.");
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
