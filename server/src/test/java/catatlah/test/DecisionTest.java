package catatlah.test;

import catatlah.agent.NumberCheck;
import catatlah.core.Money;
import catatlah.decision.ContextBuilder;
import catatlah.decision.PurchaseDecision;
import catatlah.decision.PurchaseDecision.Verdict;
import catatlah.ledger.Entry;
import catatlah.ledger.LedgerBook;
import catatlah.ledger.UserProfile;
import catatlah.storage.EventLog;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static catatlah.test.Check.*;

public class DecisionTest {

    private final PurchaseDecision engine = new PurchaseDecision();

    private static Money rm(String s) {
        return Money.myr(s);
    }

    private static PurchaseDecision.Context ctx(String cost, String cash, String obligations, Integer days,
                                                String requiredDaily, String income, String bnpl) {
        return new PurchaseDecision.Context(rm(cost), cash == null ? null : rm(cash), null, null,
                obligations == null ? null : rm(obligations), days, requiredDaily == null ? null : rm(requiredDaily),
                income == null ? null : rm(income), bnpl == null ? null : rm(bnpl),
                PurchaseDecision.Thresholds.defaults("MYR"));
    }

    public void testSafe() {
        PurchaseDecision.Result r = engine.decide(ctx("50", "2000", "100", 20, null, "3000", "0"));
        eq(Verdict.SAFE, r.verdict());
        eq("1850.00", r.numbers().get("margin"));
        eq("92.50", r.numbers().get("dailyRoom"));
    }

    public void testOverBudget() {
        PurchaseDecision.Result r = engine.decide(ctx("300", "350", "100", 10, null, null, null));
        eq(Verdict.OVER_BUDGET, r.verdict());
        eq("-50.00", r.numbers().get("margin"));
        contains(PurchaseDecision.explain(r), "RM 50.00 short");
    }

    public void testDeferToPayday() {
        PurchaseDecision.Result r = engine.decide(ctx("100", "130", "10", 5, null, null, null));
        eq(Verdict.DEFER_TO_PAYDAY, r.verdict());
    }

    public void testSameLowRoomFarFromPaydayIsCautionNotDefer() {
        PurchaseDecision.Result r = engine.decide(ctx("100", "130", "10", 20, null, null, null));
        eq(Verdict.CAUTION, r.verdict());
    }

    public void testDelaysGoal() {
        PurchaseDecision.Result r = engine.decide(ctx("300", "5000", "0", 20, "20", "6000", "0"));
        eq(Verdict.DELAYS_GOAL, r.verdict());
        eq(15L, r.numbers().get("goalDelayDays"));
    }

    public void testGoalDelayUsesAFloorOfOneRinggitADay() {
        PurchaseDecision.Result r = engine.decide(ctx("10", "5000", "0", 20, "0.10", "6000", "0"));
        eq(10L, r.numbers().get("goalDelayDays"));
    }

    public void testCautionWhenBufferIsThin() {
        PurchaseDecision.Result r = engine.decide(ctx("100", "500", "0", 2, null, "3000", "0"));
        eq(Verdict.CAUTION, r.verdict());
    }

    public void testBnplLoadRaisesCaution() {
        PurchaseDecision.Result r = engine.decide(ctx("10", "5000", "0", 20, null, "2000", "500"));
        eq(Verdict.CAUTION, r.verdict());
        isTrue(r.findings().stream().anyMatch(f -> f.rule().equals("bnpl-load")), "bnpl rule fired");
    }

    public void testInsufficientDataWhenCashAndIncomeAreUnknown() {
        PurchaseDecision.Result r = engine.decide(ctx("10", null, "0", 10, null, null, null));
        eq(Verdict.INSUFFICIENT_DATA, r.verdict());
        eq(null, r.numbers().get("margin"));
    }

    public void testMostSevereFindingWins() {
        PurchaseDecision.Result r = engine.decide(ctx("400", "350", "0", 5, "1", "3000", "1000"));
        eq(Verdict.OVER_BUDGET, r.verdict());
        isTrue(r.findings().size() >= 2, "several findings recorded");
        eq(Verdict.OVER_BUDGET, r.findings().get(0).verdict());
    }

    public void testRejectsNonPositiveCost() {
        fails(IllegalArgumentException.class, () -> engine.decide(ctx("0", "100", "0", 10, null, null, null)));
    }

    public void testExplanationOnlyUsesComputedNumbers() {
        for (PurchaseDecision.Context c : List.of(
                ctx("50", "2000", "100", 20, null, "3000", "0"),
                ctx("300", "350", "100", 10, null, null, null),
                ctx("100", "130", "10", 5, null, null, null),
                ctx("300", "5000", "0", 20, "20", "6000", "0"),
                ctx("100", "500", "0", 2, null, "3000", "0"))) {
            PurchaseDecision.Result r = engine.decide(c);
            List<String> facts = new ArrayList<>();
            r.numbers().values().forEach(v -> facts.add(String.valueOf(v)));
            NumberCheck.Outcome o = NumberCheck.check(PurchaseDecision.explain(r), facts);
            isTrue(o.ok(), "explanation for " + r.verdict() + " invents numbers " + o.unknownNumbers());
        }
    }

    /** Regression: obligations are subtracted once, not twice (master plan audit item 1). */
    public void testObligationsAreCountedOnce() {
        LocalDate today = LocalDate.of(2026, 11, 20);
        LedgerBook book = new LedgerBook(new EventLog(EventLogTest.CLOCK));
        UserProfile p = new UserProfile("u");
        p.cashOnHand = rm("1000");
        p.paydayDay = 25;
        p.bills.add(new UserProfile.Bill("Phone", rm("50"), 22));
        p.instalments.add(new UserProfile.Instalment("PayLater", rm("100"), today.plusDays(2), false, false));
        p.instalments.add(new UserProfile.Instalment("PayLater", rm("100"), today.plusDays(40), false, false));
        PurchaseDecision.Context c = ContextBuilder.purchase(p, book, rm("10"), today);
        eq(rm("150"), c.obligationsBeforePayday());
        eq(5, c.daysToPayday());
        PurchaseDecision.Result r = engine.decide(c);
        eq("840.00", r.numbers().get("margin"));
    }

    public void testContextUsesIncomeSincePaydayWhenNoCashOnHand() {
        LocalDate today = LocalDate.of(2026, 11, 20);
        LedgerBook book = new LedgerBook(new EventLog(EventLogTest.CLOCK));
        book.add(book.newEntry("u", "Income", rm("1000"), Entry.Direction.IN, "Income", "Salary",
                LocalDate.of(2026, 11, 15), "manual"), "t");
        book.add(book.newEntry("u", "Expenses", rm("200"), Entry.Direction.OUT, "Food", "Food",
                LocalDate.of(2026, 11, 18), "manual"), "t");
        book.add(book.newEntry("u", "Expenses", rm("999"), Entry.Direction.OUT, "Food", "Before payday",
                LocalDate.of(2026, 11, 10), "manual"), "t");
        UserProfile p = new UserProfile("u");
        p.paydayDay = 15;
        PurchaseDecision.Context c = ContextBuilder.purchase(p, book, rm("50"), today);
        eq(rm("1000"), c.incomeSincePayday());
        eq(rm("200"), c.spentSincePayday());
        eq(25, c.daysToPayday());
        eq("750.00", engine.decide(c).numbers().get("margin"));
    }

    public void testPaydayDatesAcrossMonthEnds() {
        UserProfile p = new UserProfile("u");
        p.paydayDay = 31;
        eq(LocalDate.of(2026, 11, 30), p.nextPayday(LocalDate.of(2026, 11, 20)));
        eq(LocalDate.of(2026, 12, 31), p.nextPayday(LocalDate.of(2026, 11, 30)));
        eq(LocalDate.of(2026, 10, 31), p.lastPayday(LocalDate.of(2026, 11, 20)));
        p.paydayDay = 25;
        eq(LocalDate.of(2026, 12, 25), p.nextPayday(LocalDate.of(2026, 11, 25)));
        eq(LocalDate.of(2026, 11, 25), p.lastPayday(LocalDate.of(2026, 11, 25)));
    }
}
