package catatlah.receivables;

import catatlah.core.Money;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Money owed to the user (待收款). Aging, a verdict, and a reminder cap.
 * Reminders are drafts the user sends; nothing is sent automatically.
 */
public final class Receivables {

    public enum Bucket { CURRENT, DUE_SOON, OVERDUE, STALE }

    public enum Verdict { ON_TRACK, CHASE_SOON, CHASE_NOW, WRITE_OFF_REVIEW }

    public enum Status { OPEN, PAID, WRITTEN_OFF }

    public static final int MAX_REMINDERS_PER_WEEK = 2;

    public static final class Receivable {
        public final String id;
        public final String userId;
        public final String debtor;
        public final Money amount;
        public final String item;
        public final LocalDate due;
        private Status status = Status.OPEN;
        private final List<Instant> reminders = new ArrayList<>();

        public Receivable(String id, String userId, String debtor, Money amount, String item, LocalDate due) {
            this.id = Objects.requireNonNull(id);
            this.userId = Objects.requireNonNull(userId);
            this.debtor = Objects.requireNonNull(debtor);
            this.amount = Objects.requireNonNull(amount);
            this.item = item == null ? "" : item;
            this.due = Objects.requireNonNull(due);
            if (!amount.isPositive()) {
                throw new IllegalArgumentException("Amount must be positive");
            }
        }

        public Status status() {
            return status;
        }

        public List<Instant> reminders() {
            return Collections.unmodifiableList(reminders);
        }

        public void markPaid() {
            status = Status.PAID;
        }

        /** Only a person decides to write off; this is never called automatically. */
        public void writeOff() {
            status = Status.WRITTEN_OFF;
        }
    }

    private Receivables() {}

    public static Bucket bucket(Receivable r, LocalDate today) {
        long days = ChronoUnit.DAYS.between(r.due, today); // positive = late
        if (days > 30) {
            return Bucket.STALE;
        }
        if (days >= 1) {
            return Bucket.OVERDUE;
        }
        if (days >= -3) {
            return Bucket.DUE_SOON;
        }
        return Bucket.CURRENT;
    }

    public static Verdict verdict(Receivable r, LocalDate today) {
        return switch (bucket(r, today)) {
            case CURRENT -> Verdict.ON_TRACK;
            case DUE_SOON -> Verdict.CHASE_SOON;
            case OVERDUE -> Verdict.CHASE_NOW;
            case STALE -> Verdict.WRITE_OFF_REVIEW;
        };
    }

    /** At most two reminders to the same debtor in any rolling seven days. */
    public static boolean canRemind(Receivable r, Instant now) {
        if (r.status != Status.OPEN) {
            return false;
        }
        Instant weekAgo = now.minus(7, ChronoUnit.DAYS);
        long recent = r.reminders.stream().filter(t -> t.isAfter(weekAgo)).count();
        return recent < MAX_REMINDERS_PER_WEEK;
    }

    /** Records that the user sent a reminder. Refuses beyond the cap. */
    public static void recordReminder(Receivable r, Instant now) {
        if (!canRemind(r, now)) {
            throw new IllegalStateException("Reminder limit reached for " + r.debtor + " this week");
        }
        r.reminders.add(now);
    }

    /** Replays a reminder that was already recorded (used when loading the event log). */
    public static void recordReminderUnchecked(Receivable r, Instant at) {
        r.reminders.add(at);
    }

    /** Polite, fixed template (L6 fallback). Name and amount always come from the record. */
    public static String reminderDraft(Receivable r, String lang) {
        String amount = r.amount.display();
        String item = r.item.isBlank() ? "" : r.item;
        return switch (lang == null ? "en" : lang) {
            case "ms" -> "Hai " + r.debtor + ", sekadar peringatan mesra tentang " + amount
                    + (item.isEmpty() ? "" : " untuk " + item) + ". Terima kasih!";
            case "zh" -> "嗨 " + r.debtor + "，温馨提醒一下" + (item.isEmpty() ? "" : item + "的") + " " + amount + "，谢谢！";
            default -> "Hi " + r.debtor + ", a friendly reminder about " + amount
                    + (item.isEmpty() ? "" : " for " + item) + ". Thanks!";
        };
    }
}
