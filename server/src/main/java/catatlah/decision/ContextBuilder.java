package catatlah.decision;

import catatlah.core.Money;
import catatlah.investing.FirstInk;
import catatlah.ledger.LedgerBook;
import catatlah.ledger.UserProfile;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Builds decision inputs from the ledger and the user's profile. */
public final class ContextBuilder {

    private ContextBuilder() {}

    public static PurchaseDecision.Context purchase(UserProfile p, LedgerBook book, Money cost, LocalDate today) {
        String cur = p.currency;
        LocalDate next = p.nextPayday(today);
        LocalDate last = p.lastPayday(today);
        int daysToPayday = (int) ChronoUnit.DAYS.between(today, next);

        Money income = book.received(p.userId, last, today, cur);
        Money spent = book.spent(p.userId, last, today, cur);

        Money obligations = Money.zero(cur);
        Money bnpl30 = Money.zero(cur);
        for (UserProfile.Instalment i : p.instalments) {
            if (i.paid()) {
                continue;
            }
            if (!i.due().isBefore(today) && i.due().isBefore(next)) {
                obligations = obligations.plus(i.amount());
            }
            if (!i.due().isBefore(today) && !i.due().isAfter(today.plusDays(30))) {
                bnpl30 = bnpl30.plus(i.amount());
            }
        }
        for (UserProfile.Bill b : p.bills) {
            LocalDate due = nextOccurrence(today, b.dayOfMonth());
            if (due.isBefore(next)) {
                obligations = obligations.plus(b.amount());
            }
        }

        Money required = null;
        if (p.goalTarget != null && p.goalDeadline != null) {
            Money remaining = p.goalTarget.minus(p.goalSaved);
            long days = Math.max(1, ChronoUnit.DAYS.between(today, p.goalDeadline));
            if (remaining.isPositive()) {
                required = remaining.dividedBy(days);
            }
        }

        boolean incomeKnown = income.isPositive();
        return new PurchaseDecision.Context(
                cost,
                p.cashOnHand,
                incomeKnown ? income : null,
                spent,
                obligations,
                daysToPayday,
                required,
                incomeKnown ? income : null,
                bnpl30,
                PurchaseDecision.Thresholds.defaults(cur));
    }

    public static FirstInk.Input firstInk(UserProfile p, LedgerBook book, LocalDate today) {
        Money monthly = book.spent(p.userId, today.minusDays(30), today, p.currency);
        boolean late = false;
        for (UserProfile.Instalment i : p.instalments) {
            if (i.late() || (!i.paid() && i.due().isBefore(today))) {
                late = true;
                break;
            }
        }
        return new FirstInk.Input(monthly, p.emergencySaved, late, p.goalTarget != null, p.age);
    }

    private static LocalDate nextOccurrence(LocalDate today, int day) {
        LocalDate first = today.withDayOfMonth(1);
        LocalDate candidate = first.withDayOfMonth(Math.min(day, first.lengthOfMonth()));
        if (candidate.isBefore(today)) {
            LocalDate nextFirst = first.plusMonths(1);
            candidate = nextFirst.withDayOfMonth(Math.min(day, nextFirst.lengthOfMonth()));
        }
        return candidate;
    }
}
