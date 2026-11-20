package catatlah;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Money a friend owes the user (待收款). Tracks aging and reminders.
 * At most two reminders to the same person in any seven days, and the user sends them.
 */
public class Receivable {

    public static final int MAX_REMINDERS_PER_WEEK = 2;
    private static final int KEEP_REMINDERS = 20;

    private final String id;
    private final String username;
    private final String debtor;
    private final long amountSen;
    private final String item;
    private final LocalDate due;
    private String status = "OPEN";              // OPEN, PAID, WRITTEN_OFF
    private LocalDate[] reminders = new LocalDate[KEEP_REMINDERS];
    private int reminderCount = 0;

    public Receivable(String id, String username, String debtor, long amountSen, String item, LocalDate due) {
        if (amountSen <= 0 || amountSen > MoneyUtil.MAX_SEN) {
            throw new IllegalArgumentException("Amount is out of range");
        }
        if (debtor == null || debtor.isBlank()) {
            throw new IllegalArgumentException("Who owes you?");
        }
        this.id = id;
        this.username = username;
        this.debtor = debtor;
        this.amountSen = amountSen;
        this.item = item == null ? "" : item;
        this.due = due;
    }

    public String getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getDebtor() {
        return debtor;
    }

    public long getAmountSen() {
        return amountSen;
    }

    public String getItem() {
        return item;
    }

    public LocalDate getDue() {
        return due;
    }

    public String getStatus() {
        return status;
    }

    public int getReminderCount() {
        return reminderCount;
    }

    public void markPaid() {
        status = "PAID";
    }

    public void writeOff() {
        status = "WRITTEN_OFF";
    }

    /** CURRENT, DUE_SOON (within 3 days), OVERDUE (1-30 days late), STALE (over 30 days late). */
    public String bucket(LocalDate today) {
        long late = ChronoUnit.DAYS.between(due, today);
        if (late > 30) {
            return "STALE";
        }
        if (late >= 1) {
            return "OVERDUE";
        }
        if (late >= -3) {
            return "DUE_SOON";
        }
        return "CURRENT";
    }

    /** ON_TRACK, CHASE_SOON, CHASE_NOW, WRITE_OFF_REVIEW (a person decides; never automatic). */
    public String verdict(LocalDate today) {
        String b = bucket(today);
        if (b.equals("STALE")) {
            return "WRITE_OFF_REVIEW";
        }
        if (b.equals("OVERDUE")) {
            return "CHASE_NOW";
        }
        if (b.equals("DUE_SOON")) {
            return "CHASE_SOON";
        }
        return "ON_TRACK";
    }

    /** Reminders sent in the seven days up to and including today. */
    public int remindersThisWeek(LocalDate today) {
        int n = 0;
        for (int i = 0; i < reminderCount; i++) {
            if (!reminders[i].isBefore(today.minusDays(6)) && !reminders[i].isAfter(today)) {
                n++;
            }
        }
        return n;
    }

    public boolean canRemind(LocalDate today) {
        return status.equals("OPEN") && remindersThisWeek(today) < MAX_REMINDERS_PER_WEEK;
    }

    public void recordReminder(LocalDate day) {
        if (!canRemind(day)) {
            throw new IllegalStateException("You have already reminded " + debtor + " twice this week.");
        }
        addReminder(day);
    }

    private void addReminder(LocalDate day) {
        if (reminderCount == reminders.length) {
            for (int i = 0; i < reminders.length - 1; i++) {
                reminders[i] = reminders[i + 1];
            }
            reminderCount--;
        }
        reminders[reminderCount++] = day;
    }

    /** A polite, fixed reminder in English, Malay or Chinese. Name and amount come from the record. */
    public String reminderText(String lang) {
        String amount = MoneyUtil.format(amountSen);
        String forItem = item.isBlank() ? "" : item;
        if ("ms".equals(lang)) {
            return "Hai " + debtor + ", sekadar peringatan mesra tentang " + amount
                    + (forItem.isEmpty() ? "" : " untuk " + forItem) + ". Terima kasih!";
        }
        if ("zh".equals(lang)) {
            return "嗨 " + debtor + "，温馨提醒一下" + (forItem.isEmpty() ? "" : forItem + "的 ") + amount + "，谢谢！";
        }
        return "Hi " + debtor + ", a friendly reminder about " + amount
                + (forItem.isEmpty() ? "" : " for " + forItem) + ". Thanks!";
    }

    /** receivables.txt: id|username|debtor|amountSen|item|due|status|reminder dates comma-separated */
    public String[] toFields() {
        StringBuilder dates = new StringBuilder();
        for (int i = 0; i < reminderCount; i++) {
            if (i > 0) {
                dates.append(',');
            }
            dates.append(reminders[i]);
        }
        return new String[]{id, username, debtor, Long.toString(amountSen), item, due.toString(), status,
                dates.toString()};
    }

    public static Receivable fromFields(String[] f) {
        Receivable r = new Receivable(f[0], f[1], f[2], Long.parseLong(f[3]), f[4], LocalDate.parse(f[5]));
        r.status = f[6];
        if (f.length > 7 && !f[7].isEmpty()) {
            String[] parts = f[7].split(",");
            for (String p : parts) {
                r.addReminder(LocalDate.parse(p));
            }
        }
        return r;
    }
}
