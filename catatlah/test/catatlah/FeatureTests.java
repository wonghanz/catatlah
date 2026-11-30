package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.contains;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.invalid;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.time.LocalDate;

/** The money decisions: purchase check, split bill, owed money, receipts, sentences, First Ink. */
final class FeatureTests {

    private static final LocalDate TODAY = CoreTests.TODAY;

    private FeatureTests() {
    }

    private static PurchaseCheck pc(boolean known, long avail, long oblig, long cost, int days, long daily, long income,
                                    long bnpl) {
        return new PurchaseCheck("item", cost, known, avail, oblig, days, daily, income, bnpl);
    }

    static void run() {
        suite("PurchaseCheck (the decision ladder)");
        test("no numbers means INSUFFICIENT_DATA", () -> {
            eq(PurchaseCheck.INSUFFICIENT_DATA, pc(false, 0, 0, 1000, 10, 0, 0, 0).getVerdict(), "verdict");
        });
        test("short before payday means OVER_BUDGET", () -> {
            PurchaseCheck c = pc(true, 10000, 2000, 9000, 10, 0, 0, 0);
            eq(PurchaseCheck.OVER_BUDGET, c.getVerdict(), "verdict");
            eq(-1000L, c.getMarginSen(), "margin = A - O - C");
        });
        test("thin daily room close to payday means DEFER_TO_PAYDAY", () -> {
            PurchaseCheck c = pc(true, 50000, 0, 46000, 5, 0, 0, 0);
            eq(800L, c.getDailyRoomSen(), "S = M / P");
            eq(PurchaseCheck.DEFER_TO_PAYDAY, c.getVerdict(), "verdict");
        });
        test("same thin room far from payday is only CAUTION", () -> {
            eq(PurchaseCheck.CAUTION, pc(true, 50000, 0, 26000, 30, 0, 0, 0).getVerdict(), "verdict");
        });
        test("long goal delay means DELAYS_GOAL", () -> {
            PurchaseCheck c = pc(true, 500000, 0, 30000, 20, 2000, 0, 0);
            eq(15L, c.getGoalDelayDays(), "d = ceil(C / r)");
            eq(PurchaseCheck.DELAYS_GOAL, c.getVerdict(), "verdict");
        });
        test("small buffer against income means CAUTION", () -> {
            eq(PurchaseCheck.CAUTION, pc(true, 100000, 0, 10000, 30, 0, 800000, 0).getVerdict(), "verdict");
        });
        test("heavy BNPL means CAUTION", () -> {
            eq(PurchaseCheck.CAUTION, pc(true, 200000, 0, 5000, 10, 0, 100000, 30000).getVerdict(), "verdict");
        });
        test("comfortable means SAFE", () -> {
            PurchaseCheck c = pc(true, 200000, 0, 5000, 10, 0, 0, 0);
            eq(PurchaseCheck.SAFE, c.getVerdict(), "verdict");
            check(c.explain().contains("RM 1,950.00"), "explanation uses the computed margin");
        });
        test("the most severe verdict wins", () -> {
            eq(PurchaseCheck.OVER_BUDGET, pc(true, 10000, 0, 30000, 3, 1000, 0, 0).getVerdict(), "over beats goal");
        });
        test("payday today counts as one day", () -> {
            eq(9000L, pc(true, 10000, 0, 1000, 0, 0, 0, 0).getDailyRoomSen(), "P = max(P, 1)");
        });

        test("a BNPL-only CAUTION is explained by the instalments, not by spare money", () -> {
            PurchaseCheck c = pc(true, 200000, 0, 5000, 10, 0, 100000, 20001);
            eq(PurchaseCheck.CAUTION, c.getVerdict(), "verdict");
            contains(c.explain(), "Instalments due in the next 30 days", "the real reason");
            check(!c.explain().startsWith("Affordable"), "not the generic spare-money sentence");
            contains(c.facts(), "200.01", "the AI can cite the instalment figure");
        });

        suite("SplitBill");
        test("equal shares add up exactly", () -> {
            long[] s = SplitBill.equalShares(10000, new String[]{"me", "Ali", "Bala"});
            eq(3334L, s[0], "first takes the extra sen");
            eq(3333L, s[1], "second");
            eq(10000L, s[0] + s[1] + s[2], "sum");
        });
        test("percent shares use largest remainder", () -> {
            long[] s = SplitBill.percentShares(101, new String[]{"a", "b"}, new int[]{50, 50});
            eq(101L, s[0] + s[1], "sum");
            long[] t = SplitBill.percentShares(1000, new String[]{"a", "b", "c"}, new int[]{33, 33, 34});
            eq(330L, t[0], "33%");
            eq(340L, t[2], "34%");
        });
        test("bad input is refused", () -> {
            invalid(() -> SplitBill.percentShares(1000, new String[]{"a", "b"}, new int[]{50, 40}), "not 100");
            invalid(() -> SplitBill.equalShares(1000, new String[]{"Ali", "ali"}), "duplicate name");
            invalid(() -> SplitBill.equalShares(0, new String[]{"a", "b"}), "zero total");
        });
        test("settling takes at most n-1 transfers", () -> {
            String[] people = {"me", "Ali", "Bala", "Chong"};
            long[] shares = SplitBill.equalShares(12000, people);
            SplitBill.Transfer[] t = SplitBill.settleOnePayer(people, shares, 0);
            eq(3, t.length, "transfers");
            for (SplitBill.Transfer x : t) {
                eq("me", x.getTo(), "all pay the payer");
                eq(3000L, x.getAmountSen(), "each pays their share");
            }
            long[] paid = {5000, 7000, 0, 0};
            SplitBill.Transfer[] u = SplitBill.settle(people, paid, shares);
            check(u.length <= 3, "at most n-1");
            invalid(() -> SplitBill.settle(people, new long[]{1, 0, 0, 0}, shares), "unbalanced");
        });

        suite("Receivable (money owed to me)");
        test("aging buckets and verdicts", () -> {
            Receivable r = new Receivable("R0001", "aina", "Ali", 3000, "Dinner", TODAY);
            eq("CURRENT", r.bucket(TODAY.minusDays(4)), "far from due");
            eq("DUE_SOON", r.bucket(TODAY.minusDays(3)), "3 days before");
            eq("CHASE_SOON", r.verdict(TODAY), "due today");
            eq("OVERDUE", r.bucket(TODAY.plusDays(1)), "a day late");
            eq("CHASE_NOW", r.verdict(TODAY.plusDays(30)), "30 days late");
            eq("WRITE_OFF_REVIEW", r.verdict(TODAY.plusDays(31)), "31 days late");
        });
        test("two reminders per rolling week", () -> {
            Receivable r = new Receivable("R0001", "aina", "Ali", 3000, "Dinner", TODAY);
            r.recordReminder(TODAY);
            r.recordReminder(TODAY.plusDays(1));
            check(!r.canRemind(TODAY.plusDays(2)), "third in the week refused");
            boolean threw = false;
            try {
                r.recordReminder(TODAY.plusDays(2));
            } catch (IllegalStateException e) {
                threw = true;
            }
            check(threw, "recordReminder enforces the cap");
            check(r.canRemind(TODAY.plusDays(7)), "allowed again after a week");
            Receivable back = Receivable.fromFields(r.toFields());
            eq(2, back.remindersThisWeek(TODAY.plusDays(1)), "reminders survive saving");
        });
        test("reminder text keeps name and amount in three languages", () -> {
            Receivable r = new Receivable("R0001", "aina", "Ali", 3000, "Dinner", TODAY);
            for (String lang : new String[]{"en", "ms", "zh"}) {
                String t = r.reminderText(lang);
                check(t.contains("Ali") && t.contains("RM 30.00"), lang + ": " + t);
            }
        });

        suite("ReceiptReader");
        String receipt = "KEDAI MAMAK ALI\nTax Invoice\nDate: 15/11/2026  13:05\nNasi Lemak Ayam 7.50\n"
                + "Teh Tarik 2.80\nSST 6% 0.62\nRounding -0.02\nTOTAL RM 10.90\nCASH 20.00\nCHANGE 9.10\n";
        test("reads a Malaysian receipt", () -> {
            ReceiptReader r = new ReceiptReader(receipt);
            eq("KEDAI MAMAK ALI", r.getMerchant(), "merchant");
            eq(LocalDate.of(2026, 11, 15), r.getDate(), "date");
            eq(1090L, r.getTotalSen(), "total");
            eq(62L, r.getTaxSen(), "SST");
            eq(2, r.getItemCount(), "items");
            eq("OCR_CONFIRMED", r.check(new Ledger(), "aina"), "verdict");
        });
        test("totals that do not add up need review", () -> {
            ReceiptReader r = new ReceiptReader(receipt.replace("TOTAL RM 10.90", "TOTAL RM 19.90"));
            eq("NEEDS_REVIEW", r.check(new Ledger(), "aina"), "verdict");
        });
        test("5-sen cash rounding without a rounding line is accepted", () -> {
            ReceiptReader r = new ReceiptReader(receipt.replace("Rounding -0.02\n", ""));
            eq("OCR_CONFIRMED", r.check(new Ledger(), "aina"), "10.92 rounds to 10.90");
            ReceiptReader off = new ReceiptReader(receipt.replace("Rounding -0.02\n", "").replace("10.90", "10.85"));
            eq("NEEDS_REVIEW", off.check(new Ledger(), "aina"), "7 sen off is not rounding");
        });
        test("grand total wins over subtotal and a missing date needs review", () -> {
            ReceiptReader r = new ReceiptReader("99 SPEEDMART\nItem A 5.00\nSUBTOTAL 5.00\nGRAND TOTAL 5.00\n");
            eq(500L, r.getTotalSen(), "total");
            eq("NEEDS_REVIEW", r.check(null, "aina"), "no date");
        });
        test("a receipt already in the ledger is a duplicate suspect", () -> {
            Ledger l = new Ledger();
            l.add(new ExpenseRecord("E00001", "aina", 1090, LocalDate.of(2026, 11, 15), "KEDAI MAMAK ALI", "Food",
                    "receipt"));
            eq("DUPLICATE_SUSPECT", new ReceiptReader(receipt).check(l, "aina"), "verdict");
            eq("OCR_CONFIRMED", new ReceiptReader(receipt).check(l, "bala"), "other user is not a duplicate");
        });
        test("date formats", () -> {
            eq(LocalDate.of(2026, 11, 5), ReceiptReader.parseDate("05-11-2026"), "dd-MM-yyyy");
            eq(LocalDate.of(2026, 11, 5), ReceiptReader.parseDate("5 Nov 2026"), "d MMM yyyy");
            eq(null, ReceiptReader.parseDate("31/02/2026"), "impossible date");
        });

        suite("CaptureParser (one-sentence entries)");
        test("English with RM", () -> {
            CaptureParser p = new CaptureParser("lunch RM12 chicken rice", TODAY);
            eq(1200L, p.getAmountSen(), "amount");
            eq("Food", p.getCategory(), "category");
            eq("Lunch chicken rice", p.getDescription(), "description");
            eq(TODAY, p.getDate(), "date");
            check(p.getQuestion() == null, "nothing to ask");
        });
        test("Malay and yesterday", () -> {
            CaptureParser p = new CaptureParser("grab 15.50 semalam", TODAY);
            eq(1550L, p.getAmountSen(), "amount");
            eq("Transport", p.getCategory(), "category");
            eq(TODAY.minusDays(1), p.getDate(), "semalam");
        });
        test("currency suffix", () -> {
            CaptureParser p = new CaptureParser("lunch 18 ringgit", TODAY);
            eq(1800L, p.getAmountSen(), "amount");
            eq("Food", p.getCategory(), "category");
        });
        test("income words", () -> {
            CaptureParser p = new CaptureParser("allowance 800 income", TODAY);
            check(p.isIncome(), "income");
            eq(80000L, p.getAmountSen(), "amount");
        });
        test("category is guessed from words (used for split bills too)", () -> {
            eq("Entertainment", CaptureParser.guessCategory("Movie night"), "movie");
            eq("Food", CaptureParser.guessCategory("Dinner"), "dinner");
            eq("Transport", CaptureParser.guessCategory("Grab to KLCC"), "grab");
            eq("Bills", CaptureParser.guessCategory("Unifi"), "bill");
            eq("Other", CaptureParser.guessCategory("Gift for Mei"), "no match");
        });
        test("picks the price, not the quantity", () -> {
            CaptureParser p = new CaptureParser("2 nasi lemak 7.50", TODAY);
            eq(750L, p.getAmountSen(), "amount");
            check(p.getQuestion() != null, "asks to confirm when unsure");
        });
        test("asks instead of guessing", () -> {
            CaptureParser p = new CaptureParser("lunch with friends", TODAY);
            check(!p.hasAmount(), "no amount");
            eq("How much was it?", p.getQuestion(), "question");
        });
        test("last weekday", () -> {
            CaptureParser p = new CaptureParser("movie 25 last friday", TODAY);
            eq(LocalDate.of(2026, 11, 13), p.getDate(), "20 Nov 2026 is a Friday, so last Friday is the 13th");
            eq("Entertainment", p.getCategory(), "category");
        });

        suite("FirstInk (investing readiness)");
        test("buffer comes first, with an RM1,000 floor", () -> {
            FirstInk f = new FirstInk(0, 50000, false, true, 21);
            eq(FirstInk.BUILD_BUFFER, f.getStep(), "step");
            check(f.getMessage().contains("RM 500.00"), "needs RM500 more: " + f.getMessage());
            eq(FirstInk.BUILD_BUFFER, new FirstInk(150000, 120000, false, true, 21).getStep(), "a month of spending");
        });
        test("then late debt, then a goal, then learning", () -> {
            eq(FirstInk.CLEAR_DEBT_FIRST, new FirstInk(50000, 200000, true, true, 21).getStep(), "debt");
            eq(FirstInk.SET_GOAL, new FirstInk(50000, 200000, false, false, 21).getStep(), "goal");
            FirstInk ready = new FirstInk(50000, 200000, false, true, 21);
            eq(FirstInk.READY_TO_LEARN, ready.getStep(), "ready");
            check(ready.isShowInvestLink(), "adult sees the official link");
        });
        test("under 18 gets education only", () -> {
            FirstInk minor = new FirstInk(50000, 200000, false, true, 16);
            eq(FirstInk.READY_TO_LEARN, minor.getStep(), "step");
            check(minor.isEducationOnly() && !minor.isShowInvestLink(), "no link for minors");
            check(!minor.getMessage().contains("myASNB"), "no product named");
        });

        suite("Profile paydays");
        test("next and last payday, short months", () -> {
            Profile p = new Profile("aina");
            p.setPaydayDay(25);
            eq(LocalDate.of(2026, 11, 25), p.nextPayday(TODAY), "next");
            eq(LocalDate.of(2026, 10, 25), p.lastPayday(TODAY), "last");
            p.setPaydayDay(31);
            eq(LocalDate.of(2026, 11, 30), p.nextPayday(TODAY), "31st in November is the 30th");
            p.setPaydayDay(20);
            eq(LocalDate.of(2026, 12, 20), p.nextPayday(TODAY), "payday today: next is next month");
            p.setPaydayDay(0);
            eq(TODAY.plusDays(30), p.nextPayday(TODAY), "unknown payday: 30 days");
        });
    }
}
