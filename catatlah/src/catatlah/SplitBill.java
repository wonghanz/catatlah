package catatlah;

/**
 * Split bill maths in whole sen. Shares always add up exactly to the total, and settling takes
 * at most (people - 1) transfers. Nothing is paid by the app: it only says who pays whom.
 */
public class SplitBill {

    /** One payment someone should make to settle the bill. */
    public static class Transfer {
        private final String from;
        private final String to;
        private final long amountSen;

        public Transfer(String from, String to, long amountSen) {
            this.from = from;
            this.to = to;
            this.amountSen = amountSen;
        }

        public String getFrom() {
            return from;
        }

        public String getTo() {
            return to;
        }

        public long getAmountSen() {
            return amountSen;
        }

        @Override
        public String toString() {
            return from + " pays " + to + " " + MoneyUtil.format(amountSen);
        }
    }

    private SplitBill() {
    }

    /** Equal shares. The first people in the list take the leftover sen, one each (RM100 / 3 = 33.34, 33.33, 33.33). */
    public static long[] equalShares(long totalSen, String[] people) throws InvalidInputException {
        checkPeople(people);
        if (totalSen <= 0) {
            throw new InvalidInputException("The total must be more than zero.");
        }
        int n = people.length;
        long[] shares = new long[n];
        long base = totalSen / n;
        long left = totalSen - base * n;
        for (int i = 0; i < n; i++) {
            shares[i] = base + (i < left ? 1 : 0);
        }
        return shares;
    }

    /**
     * Shares by whole-number percentages that must add up to 100. Leftover sen go to the largest
     * remainders first (largest-remainder method), so the shares still add up exactly.
     */
    public static long[] percentShares(long totalSen, String[] people, int[] percents) throws InvalidInputException {
        checkPeople(people);
        if (totalSen <= 0) {
            throw new InvalidInputException("The total must be more than zero.");
        }
        if (percents.length != people.length) {
            throw new InvalidInputException("Give one percentage per person.");
        }
        int sum = 0;
        for (int p : percents) {
            if (p < 0) {
                throw new InvalidInputException("Percentages cannot be negative.");
            }
            sum += p;
        }
        if (sum != 100) {
            throw new InvalidInputException("Percentages add up to " + sum + ", not 100.");
        }
        int n = people.length;
        long[] shares = new long[n];
        long[] remainder = new long[n];
        long given = 0;
        for (int i = 0; i < n; i++) {
            long exact = totalSen * percents[i];
            shares[i] = exact / 100;
            remainder[i] = exact % 100;
            given += shares[i];
        }
        long left = totalSen - given;
        boolean[] used = new boolean[n];
        for (int k = 0; k < left; k++) {
            int best = -1;
            for (int i = 0; i < n; i++) {
                if (!used[i] && (best < 0 || remainder[i] > remainder[best])) {
                    best = i;
                }
            }
            shares[best]++;
            used[best] = true;
        }
        return shares;
    }

    /**
     * Who pays whom. paid[i] is what person i paid, owed[i] their share. The person who owes most pays the
     * person owed most, until everyone is even.
     */
    public static Transfer[] settle(String[] people, long[] paid, long[] owed) throws InvalidInputException {
        int n = people.length;
        long[] net = new long[n];
        long check = 0;
        for (int i = 0; i < n; i++) {
            net[i] = paid[i] - owed[i];
            check += net[i];
        }
        if (check != 0) {
            throw new InvalidInputException("Payments and shares do not balance (off by " + MoneyUtil.format(check) + ").");
        }
        Transfer[] transfers = new Transfer[Math.max(0, n - 1)];
        int count = 0;
        while (true) {
            int debtor = -1;
            int creditor = -1;
            for (int i = 0; i < n; i++) {
                if (net[i] < 0 && (debtor < 0 || net[i] < net[debtor])) {
                    debtor = i;
                }
                if (net[i] > 0 && (creditor < 0 || net[i] > net[creditor])) {
                    creditor = i;
                }
            }
            if (debtor < 0 || creditor < 0) {
                break;
            }
            long amount = Math.min(-net[debtor], net[creditor]);
            if (count == transfers.length) {
                Transfer[] bigger = new Transfer[transfers.length + 4];
                for (int i = 0; i < count; i++) {
                    bigger[i] = transfers[i];
                }
                transfers = bigger;
            }
            transfers[count++] = new Transfer(people[debtor], people[creditor], amount);
            net[debtor] += amount;
            net[creditor] -= amount;
        }
        Transfer[] out = new Transfer[count];
        for (int i = 0; i < count; i++) {
            out[i] = transfers[i];
        }
        return out;
    }

    /** Settlement when one person paid the whole bill. */
    public static Transfer[] settleOnePayer(String[] people, long[] shares, int payerIndex) throws InvalidInputException {
        long total = 0;
        for (long s : shares) {
            total += s;
        }
        long[] paid = new long[people.length];
        paid[payerIndex] = total;
        return settle(people, paid, shares);
    }

    private static void checkPeople(String[] people) throws InvalidInputException {
        if (people == null || people.length == 0) {
            throw new InvalidInputException("Add at least one person.");
        }
        for (int i = 0; i < people.length; i++) {
            if (people[i] == null || people[i].isBlank()) {
                throw new InvalidInputException("A name is empty.");
            }
            for (int j = i + 1; j < people.length; j++) {
                if (people[i].equalsIgnoreCase(people[j])) {
                    throw new InvalidInputException(people[i] + " is listed twice.");
                }
            }
        }
    }
}
