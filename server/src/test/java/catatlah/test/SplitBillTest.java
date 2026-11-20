package catatlah.test;

import catatlah.core.Money;
import catatlah.split.SplitBill;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static catatlah.test.Check.*;

public class SplitBillTest {

    private static Money rm(String s) {
        return Money.myr(s);
    }

    public void testEqualSplitAddsUpToTheSen() {
        Map<String, Money> s = SplitBill.equal(rm("100.00"), List.of("A", "B", "C"));
        eq(rm("33.34"), s.get("A"));
        eq(rm("33.33"), s.get("B"));
        eq(rm("33.33"), s.get("C"));
    }

    public void testRandomSplitsAlwaysSumExactly() {
        Random random = new Random(42);
        for (int i = 0; i < 3000; i++) {
            long total = random.nextInt(10_000_000);
            int n = 1 + random.nextInt(9);
            List<String> people = new ArrayList<>();
            for (int k = 0; k < n; k++) {
                people.add("p" + k);
            }
            Map<String, Money> shares = SplitBill.equal(Money.of(total, "MYR"), people);
            long sum = shares.values().stream().mapToLong(Money::sen).sum();
            eq(total, sum, "equal split of " + total + " among " + n);
            long max = shares.values().stream().mapToLong(Money::sen).max().orElse(0);
            long min = shares.values().stream().mapToLong(Money::sen).min().orElse(0);
            isTrue(max - min <= 1, "shares differ by at most one sen");

            Map<String, Double> pct = new LinkedHashMap<>();
            double left = 100.0;
            for (int k = 0; k < n - 1; k++) {
                double p = Math.floor(random.nextDouble() * left * 100) / 100;
                pct.put("p" + k, p);
                left -= p;
            }
            pct.put("p" + (n - 1), Math.round(left * 100) / 100.0);
            double check = pct.values().stream().mapToDouble(Double::doubleValue).sum();
            if (Math.abs(check - 100.0) <= 0.0001) {
                long pctSum = SplitBill.percent(Money.of(total, "MYR"), pct).values().stream().mapToLong(Money::sen).sum();
                eq(total, pctSum, "percent split of " + total);
            }
        }
    }

    public void testPercentMustAddUpTo100() {
        Map<String, Double> pct = new LinkedHashMap<>();
        pct.put("A", 60.0);
        pct.put("B", 30.0);
        fails(IllegalArgumentException.class, () -> SplitBill.percent(rm("10"), pct));
    }

    public void testByItemsWithServiceCharge() {
        List<SplitBill.Item> items = List.of(
                new SplitBill.Item("Nasi ayam", rm("9.50"), List.of("Ali")),
                new SplitBill.Item("Mee goreng", rm("8.00"), List.of("Ben")),
                new SplitBill.Item("Teh ais jug", rm("6.00"), List.of("Ali", "Ben", "Chong")));
        Map<String, Money> s = SplitBill.byItems(items, rm("2.35"));
        long sum = s.values().stream().mapToLong(Money::sen).sum();
        eq(rm("25.85").sen(), sum);
        eq(3, s.size());
        isTrue(s.get("Ali").greaterThan(s.get("Chong")), "Ali ate more than Chong");
    }

    public void testSettlementBalancesWithAtMostNMinusOneTransfers() {
        Map<String, Money> shares = SplitBill.equal(rm("90.00"), List.of("Me", "Aisyah", "Wei Jie"));
        SplitBill.Result r = SplitBill.split(rm("90.00"), "Me", shares, LocalDate.of(2026, 11, 20),
                LocalDate.of(2026, 11, 20));
        eq(SplitBill.Verdict.BALANCED, r.verdict());
        eq(2, r.transfers().size());
        for (SplitBill.Transfer t : r.transfers()) {
            eq("Me", t.to());
            eq(rm("30.00"), t.amount());
        }
    }

    public void testComplexSettlement() {
        Map<String, Money> paid = new LinkedHashMap<>();
        paid.put("A", rm("60"));
        paid.put("B", rm("40"));
        Map<String, Money> owed = new LinkedHashMap<>();
        owed.put("A", rm("25"));
        owed.put("B", rm("25"));
        owed.put("C", rm("25"));
        owed.put("D", rm("25"));
        List<SplitBill.Transfer> t = SplitBill.settle(paid, owed);
        isTrue(t.size() <= 3, "at most n-1 transfers");
        Map<String, Long> net = new LinkedHashMap<>();
        paid.forEach((k, v) -> net.merge(k, v.sen(), Long::sum));
        owed.forEach((k, v) -> net.merge(k, -v.sen(), Long::sum));
        for (SplitBill.Transfer x : t) {
            net.merge(x.from(), x.amount().sen(), Long::sum);
            net.merge(x.to(), -x.amount().sen(), Long::sum);
        }
        net.values().forEach(v -> eq(0L, v, "everyone settles to zero"));
    }

    public void testUnbalancedSettlementIsRefused() {
        fails(IllegalArgumentException.class, () -> SplitBill.settle(Map.of("A", rm("10")), Map.of("A", rm("5"))));
    }

    public void testMismatchAndOldBills() {
        Map<String, Money> shares = new LinkedHashMap<>();
        shares.put("A", rm("10"));
        shares.put("B", rm("9"));
        SplitBill.Result r = SplitBill.split(rm("20"), "A", shares, null, null);
        eq(SplitBill.Verdict.NEEDS_ADJUSTMENT, r.verdict());
        contains(r.note(), "RM 1.00");

        Map<String, Money> ok = SplitBill.equal(rm("20"), List.of("A", "B"));
        SplitBill.Result old = SplitBill.split(rm("20"), "A", ok, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 20));
        eq(SplitBill.Verdict.SETTLE_NOW, old.verdict());
    }

    public void testBadInput() {
        fails(IllegalArgumentException.class, () -> SplitBill.equal(rm("10"), List.of()));
        fails(IllegalArgumentException.class, () -> SplitBill.equal(rm("10"), List.of("A", "A")));
        fails(IllegalArgumentException.class, () -> SplitBill.equal(rm("-10"), List.of("A")));
    }
}
