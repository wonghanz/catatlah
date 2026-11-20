package catatlah.test;

import catatlah.core.Money;
import catatlah.receivables.Receivables;
import catatlah.receivables.Receivables.Bucket;
import catatlah.receivables.Receivables.Verdict;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import static catatlah.test.Check.*;

public class ReceivablesTest {

    static final LocalDate TODAY = LocalDate.of(2026, 11, 20);

    private static Receivables.Receivable owed(LocalDate due) {
        return new Receivables.Receivable("r1", "u", "Aisyah", Money.myr("24.00"), "Mamak dinner", due);
    }

    public void testAgingBoundaries() {
        eq(Bucket.CURRENT, Receivables.bucket(owed(TODAY.plusDays(4)), TODAY));
        eq(Bucket.DUE_SOON, Receivables.bucket(owed(TODAY.plusDays(3)), TODAY));
        eq(Bucket.DUE_SOON, Receivables.bucket(owed(TODAY), TODAY));
        eq(Bucket.OVERDUE, Receivables.bucket(owed(TODAY.minusDays(1)), TODAY));
        eq(Bucket.OVERDUE, Receivables.bucket(owed(TODAY.minusDays(30)), TODAY));
        eq(Bucket.STALE, Receivables.bucket(owed(TODAY.minusDays(31)), TODAY));
        eq(Verdict.WRITE_OFF_REVIEW, Receivables.verdict(owed(TODAY.minusDays(60)), TODAY));
        eq(Verdict.CHASE_NOW, Receivables.verdict(owed(TODAY.minusDays(2)), TODAY));
    }

    public void testTwoRemindersPerRollingWeek() {
        Receivables.Receivable r = owed(TODAY.minusDays(2));
        Instant now = Instant.parse("2026-11-20T04:00:00Z");
        Receivables.recordReminder(r, now.minus(6, ChronoUnit.DAYS));
        Receivables.recordReminder(r, now.minus(1, ChronoUnit.DAYS));
        isFalse(Receivables.canRemind(r, now), "third reminder inside the week is blocked");
        fails(IllegalStateException.class, () -> Receivables.recordReminder(r, now));
        isTrue(Receivables.canRemind(r, now.plus(2, ChronoUnit.DAYS)), "allowed once the oldest leaves the window");
    }

    public void testPaidCannotBeReminded() {
        Receivables.Receivable r = owed(TODAY.minusDays(2));
        r.markPaid();
        isFalse(Receivables.canRemind(r, Instant.parse("2026-11-20T04:00:00Z")), "paid items get no reminders");
    }

    public void testRemindersUseTheRecordAndStayPolite() {
        Receivables.Receivable r = owed(TODAY);
        for (String lang : new String[]{"en", "ms", "zh", null}) {
            String text = Receivables.reminderDraft(r, lang);
            contains(text, "Aisyah");
            contains(text, "RM 24.00");
            notContains(text.toLowerCase(), "or else");
        }
    }

    public void testAmountMustBePositive() {
        fails(IllegalArgumentException.class,
                () -> new Receivables.Receivable("r", "u", "A", Money.myr("0"), "", TODAY));
    }
}
