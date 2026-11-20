package catatlah.split;

import catatlah.core.Money;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Split bill maths in integer sen. Shares always add up exactly to the total
 * (largest-remainder method), and settlement needs at most n-1 transfers.
 * No money is moved: the result is a list of who should pay whom.
 */
public final class SplitBill {

    public enum Verdict { BALANCED, NEEDS_ADJUSTMENT, SETTLE_NOW }

    public record Item(String name, Money price, List<String> sharedBy) {}

    public record Transfer(String from, String to, Money amount) {}

    public record Result(Map<String, Money> shares, List<Transfer> transfers, Verdict verdict, String note) {}

    private SplitBill() {}

    /** Equal split. The first people in the list absorb the leftover sen, one each. */
    public static Map<String, Money> equal(Money total, List<String> people) {
        requirePeople(people);
        Map<String, Double> weights = new LinkedHashMap<>();
        for (String p : people) {
            weights.put(p, 1.0);
        }
        return byWeights(total, weights);
    }

    /** Percentage split; percentages must add up to 100. */
    public static Map<String, Money> percent(Money total, Map<String, Double> percents) {
        if (percents.isEmpty()) {
            throw new IllegalArgumentException("No participants");
        }
        double sum = 0;
        for (double p : percents.values()) {
            if (p < 0 || Double.isNaN(p)) {
                throw new IllegalArgumentException("Percentages must be zero or more");
            }
            sum += p;
        }
        if (Math.abs(sum - 100.0) > 0.0001) {
            throw new IllegalArgumentException("Percentages add up to " + sum + ", not 100");
        }
        return byWeights(total, percents);
    }

    /**
     * Split by item. Each item is divided among the people who shared it; tax and service (extra) are then
     * spread in proportion to each person's item total.
     */
    public static Map<String, Money> byItems(List<Item> items, Money extra) {
        if (items.isEmpty()) {
            throw new IllegalArgumentException("No items");
        }
        String cur = items.get(0).price().currency();
        Map<String, Money> sums = new LinkedHashMap<>();
        for (Item item : items) {
            if (item.price().isNegative()) {
                throw new IllegalArgumentException("Negative item price: " + item.name());
            }
            Map<String, Money> part = equal(item.price(), item.sharedBy());
            part.forEach((person, amount) -> sums.merge(person, amount, Money::plus));
        }
        if (extra != null && extra.isPositive()) {
            Map<String, Double> weights = new LinkedHashMap<>();
            long itemsTotal = 0;
            for (Money m : sums.values()) {
                itemsTotal += m.sen();
            }
            for (Map.Entry<String, Money> e : sums.entrySet()) {
                weights.put(e.getKey(), itemsTotal == 0 ? 1.0 : (double) e.getValue().sen());
            }
            Map<String, Money> extraShares = byWeights(extra, weights);
            extraShares.forEach((person, amount) -> sums.merge(person, amount, Money::plus));
        }
        sums.replaceAll((p, m) -> m == null ? Money.zero(cur) : m);
        return sums;
    }

    /** Largest-remainder allocation: floors first, then hands out the remaining sen by largest fraction. */
    static Map<String, Money> byWeights(Money total, Map<String, Double> weights) {
        if (total.isNegative()) {
            throw new IllegalArgumentException("Total must not be negative");
        }
        double weightSum = 0;
        for (double w : weights.values()) {
            weightSum += w;
        }
        if (weightSum <= 0) {
            throw new IllegalArgumentException("Weights must add up to more than zero");
        }
        List<String> people = new ArrayList<>(weights.keySet());
        long[] floors = new long[people.size()];
        double[] fractions = new double[people.size()];
        long allocated = 0;
        for (int i = 0; i < people.size(); i++) {
            double exact = total.sen() * (weights.get(people.get(i)) / weightSum);
            floors[i] = (long) Math.floor(exact);
            fractions[i] = exact - floors[i];
            allocated += floors[i];
        }
        long remaining = total.sen() - allocated;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < people.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingDouble((Integer i) -> fractions[i]).reversed().thenComparingInt(i -> i));
        for (int k = 0; k < remaining; k++) {
            floors[order.get(k % order.size())]++;
        }
        Map<String, Money> shares = new LinkedHashMap<>();
        for (int i = 0; i < people.size(); i++) {
            shares.put(people.get(i), Money.of(floors[i], total.currency()));
        }
        return shares;
    }

    /**
     * Who pays whom. Net = paid - owed. The largest debtor pays the largest creditor until everyone is at zero.
     */
    public static List<Transfer> settle(Map<String, Money> paid, Map<String, Money> owed) {
        Map<String, Long> net = new LinkedHashMap<>();
        String cur = null;
        for (Map.Entry<String, Money> e : owed.entrySet()) {
            cur = e.getValue().currency();
            net.merge(e.getKey(), -e.getValue().sen(), Long::sum);
        }
        for (Map.Entry<String, Money> e : paid.entrySet()) {
            cur = e.getValue().currency();
            net.merge(e.getKey(), e.getValue().sen(), Long::sum);
        }
        long check = 0;
        for (long v : net.values()) {
            check += v;
        }
        if (check != 0) {
            throw new IllegalArgumentException("Payments and shares do not balance (off by " + check + " sen)");
        }
        List<Transfer> transfers = new ArrayList<>();
        if (cur == null) {
            return transfers;
        }
        List<String> names = new ArrayList<>(net.keySet());
        while (true) {
            String debtor = null;
            String creditor = null;
            for (String n : names) {
                long v = net.get(n);
                if (v < 0 && (debtor == null || v < net.get(debtor))) {
                    debtor = n;
                }
                if (v > 0 && (creditor == null || v > net.get(creditor))) {
                    creditor = n;
                }
            }
            if (debtor == null || creditor == null) {
                break;
            }
            long amount = Math.min(-net.get(debtor), net.get(creditor));
            transfers.add(new Transfer(debtor, creditor, Money.of(amount, cur)));
            net.put(debtor, net.get(debtor) + amount);
            net.put(creditor, net.get(creditor) - amount);
        }
        return transfers;
    }

    /** Full split: shares, transfers and a verdict. */
    public static Result split(Money receiptTotal, String payer, Map<String, Money> shares,
                               LocalDate billDate, LocalDate today) {
        long sharesSum = 0;
        for (Money m : shares.values()) {
            sharesSum += m.sen();
        }
        if (sharesSum != receiptTotal.sen()) {
            long diff = receiptTotal.sen() - sharesSum;
            return new Result(shares, List.of(), Verdict.NEEDS_ADJUSTMENT,
                    "Items add up to " + Money.of(sharesSum, receiptTotal.currency()).display()
                            + " but the receipt says " + receiptTotal.display()
                            + " (difference " + Money.of(Math.abs(diff), receiptTotal.currency()).display() + ").");
        }
        List<Transfer> transfers = settle(Map.of(payer, receiptTotal), shares);
        boolean old = billDate != null && today != null && billDate.plusDays(7).isBefore(today);
        Verdict verdict = old && !transfers.isEmpty() ? Verdict.SETTLE_NOW : Verdict.BALANCED;
        return new Result(shares, transfers, verdict, verdict == Verdict.SETTLE_NOW
                ? "This bill is more than a week old and still unsettled." : "Shares add up to the total.");
    }

    private static void requirePeople(List<String> people) {
        if (people == null || people.isEmpty()) {
            throw new IllegalArgumentException("No participants");
        }
        if (people.stream().distinct().count() != people.size()) {
            throw new IllegalArgumentException("A participant is listed twice");
        }
    }
}
