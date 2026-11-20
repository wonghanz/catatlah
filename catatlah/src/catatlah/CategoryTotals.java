package catatlah;

import java.time.LocalDate;

/** Spending per category, in two parallel arrays with a counter. */
public class CategoryTotals {

    private String[] names = new String[8];
    private long[] totals = new long[8];
    private int count = 0;

    /** This user's spending between two dates, biggest category first. */
    public static CategoryTotals of(Ledger ledger, String username, LocalDate from, LocalDate to) {
        CategoryTotals c = new CategoryTotals();
        for (int i = 0; i < ledger.size(); i++) {
            LedgerRecord r = ledger.get(i);
            if (r.getUsername().equals(username) && r.isSpending() && !r.getDate().isBefore(from)
                    && !r.getDate().isAfter(to)) {
                c.add(r.extraField(), r.getAmountSen());
            }
        }
        c.sortDescending();
        return c;
    }

    public void add(String name, long sen) {
        for (int i = 0; i < count; i++) {
            if (names[i].equals(name)) {
                totals[i] += sen;
                return;
            }
        }
        if (count == names.length) {
            String[] n2 = new String[names.length * 2];
            long[] t2 = new long[totals.length * 2];
            for (int i = 0; i < count; i++) {
                n2[i] = names[i];
                t2[i] = totals[i];
            }
            names = n2;
            totals = t2;
        }
        names[count] = name;
        totals[count] = sen;
        count++;
    }

    /** Selection sort, largest total first. */
    public void sortDescending() {
        for (int i = 0; i < count - 1; i++) {
            int best = i;
            for (int j = i + 1; j < count; j++) {
                if (totals[j] > totals[best]) {
                    best = j;
                }
            }
            long t = totals[i];
            totals[i] = totals[best];
            totals[best] = t;
            String n = names[i];
            names[i] = names[best];
            names[best] = n;
        }
    }

    public int size() {
        return count;
    }

    public String name(int i) {
        return names[i];
    }

    public long total(int i) {
        return totals[i];
    }

    public long grandTotal() {
        long sum = 0;
        for (int i = 0; i < count; i++) {
            sum += totals[i];
        }
        return sum;
    }

    /** Whole-number share of the grand total, 0..100. */
    public int percent(int i) {
        long all = grandTotal();
        return all == 0 ? 0 : (int) Math.round(totals[i] * 100.0 / all);
    }
}
