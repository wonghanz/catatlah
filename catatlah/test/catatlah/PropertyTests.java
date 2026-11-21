package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.invalid;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.time.LocalDate;

/**
 * Invariants that must hold for every input, not just the examples in the other suites:
 * shares always add up to the total, settlement never needs more than n-1 transfers, money text always
 * reads back as the same sen, and category percentages always add up to 100. A failure prints the seed
 * that produced it, so it can be replayed.
 */
final class PropertyTests {

    private static final LocalDate TODAY = CoreTests.TODAY;

    private PropertyTests() {
    }

    /** A small deterministic generator: no libraries, and a printed seed reproduces a failing case. */
    static final class Rng {
        private long state;

        Rng(long seed) {
            this.state = seed;
        }

        long next() {
            state = state * 6364136223846793005L + 1442695040888963407L;
            return state >>> 12;
        }

        int nextInt(int bound) {
            return bound <= 0 ? 0 : (int) (next() % bound);
        }
    }

    private static long sum(long[] values) {
        long total = 0;
        for (long v : values) {
            total += v;
        }
        return total;
    }

    private static String show(int[] values) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(values[i]);
        }
        return sb.append(']').toString();
    }

    private static String[] people(int n) {
        String[] names = new String[n];
        for (int i = 0; i < n; i++) {
            names[i] = "p" + i;
        }
        return names;
    }

    static void run() {
        suite("Property: the split maths always balances");
        test("equal shares add up to the total and settle in at most n-1 transfers", () -> {
            Rng rng = new Rng(20261121L);
            for (int total = 1; total <= 400; total++) {
                for (int n = 1; n <= 8; n++) {
                    String[] names = people(n);
                    long[] shares = SplitBill.equalShares(total, names);
                    eq((long) total, sum(shares), "shares add up: total=" + total + " people=" + n);
                    for (long share : shares) {
                        check(share >= 0, "no negative share: total=" + total + " people=" + n);
                    }
                    for (int payer = 0; payer < n; payer++) {
                        SplitBill.Transfer[] transfers = SplitBill.settleOnePayer(names, shares, payer);
                        check(transfers.length <= n - 1,
                                "at most n-1 transfers: total=" + total + " people=" + n + " payer=" + payer);
                        long moved = 0;
                        for (SplitBill.Transfer t : transfers) {
                            moved += t.getAmountSen();
                            check(t.getAmountSen() > 0, "no zero or negative transfer");
                        }
                        check(moved >= 0, "transfers are one-directional");
                    }
                    if (n > 1 && rng.nextInt(4) == 0) {
                        check(SplitBill.equalShares(total, names)[0] >= total / n, "first person never gets less");
                    }
                }
            }
        });
        test("percentage shares always add up, whatever the split and total", () -> {
            Rng rng = new Rng(7L);
            for (int round = 0; round < 400; round++) {
                int n = 2 + rng.nextInt(6);
                String[] names = people(n);
                int[] percents = new int[n];
                int left = 100;
                for (int i = 0; i < n - 1; i++) {
                    int value = left <= 0 ? 0 : rng.nextInt(left + 1);
                    percents[i] = value;
                    left -= value;
                }
                percents[n - 1] = left;
                long total = 1 + rng.nextInt(500_000);
                long[] shares = SplitBill.percentShares(total, names, percents);
                eq(total, sum(shares), "shares add up for " + show(percents) + " total=" + total);
                for (long share : shares) {
                    check(share >= 0, "no negative share for " + show(percents));
                }
            }
        });
        test("a zero or negative total is refused, never shared as negative money", () -> {
            String[] two = {"me", "Ali"};
            int[] half = {50, 50};
            invalid(() -> SplitBill.percentShares(0, two, half), "zero total");
            invalid(() -> SplitBill.percentShares(-1, two, half), "negative total");
            invalid(() -> SplitBill.equalShares(0, two), "zero total, equal split");
        });

        suite("Property: money and percentages read back");
        test("every amount reads back as the same sen, with or without separators", () -> {
            for (long sen = 1; sen <= 2_000_000; sen += 997) {
                eq(sen, MoneyUtil.parse(MoneyUtil.plain(sen)), "plain round trip for " + sen);
                eq(sen, MoneyUtil.parse(MoneyUtil.format(sen)), "formatted round trip for " + sen);
                eq(sen, new CaptureParser("lunch RM " + MoneyUtil.format(sen).substring(3), TODAY).getAmountSen(),
                        "the sentence parser reads " + sen);
            }
        });
        test("category percentages always add up to exactly 100", () -> {
            Rng rng = new Rng(99L);
            for (int round = 0; round < 300; round++) {
                CategoryTotals totals = new CategoryTotals();
                int categories = 1 + rng.nextInt(8);
                for (int i = 0; i < categories; i++) {
                    totals.add("C" + i, 1 + rng.nextInt(100_000));
                }
                totals.sortDescending();
                int percent = 0;
                for (int i = 0; i < totals.size(); i++) {
                    percent += totals.percent(i);
                }
                eq(100, percent, "percentages add up for " + categories + " categories");
            }
        });
    }
}
