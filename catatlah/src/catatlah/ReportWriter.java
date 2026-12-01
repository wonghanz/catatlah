package catatlah;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Builds the text reports that are saved in data/reports/: the monthly report, the shareable
 * Spend Wrap card.
 */
public final class ReportWriter {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH);

    private ReportWriter() {
    }

    /** Facts for one month, also used to check the AI's monthly note. */
    public static String monthFacts(LedgerApp app, User user, YearMonth month) {
        String name = user.getUsername();
        LocalDate from = month.atDay(1);
        LocalDate to = lastDay(app, month);
        long spent = app.getLedger().spent(name, from, to);
        long received = app.getLedger().received(name, from, to);
        CategoryTotals cats = CategoryTotals.of(app.getLedger(), name, from, to);
        StringBuilder sb = new StringBuilder();
        sb.append("Month: ").append(month).append('\n');
        sb.append("Spent: ").append(MoneyUtil.plain(spent)).append('\n');
        sb.append("Received: ").append(MoneyUtil.plain(received)).append('\n');
        sb.append("Net: ").append(MoneyUtil.plain(received - spent)).append('\n');
        for (int i = 0; i < cats.size() && i < 4; i++) {
            sb.append("Category ").append(cats.name(i)).append(": ").append(MoneyUtil.plain(cats.total(i)))
                    .append(" (").append(cats.percent(i)).append("%)\n");
        }
        Profile p = app.getProfiles().forUser(name);
        if (p.getMonthlyBudgetSen() > 0) {
            sb.append("Budget: ").append(MoneyUtil.plain(p.getMonthlyBudgetSen())).append('\n');
        }
        sb.append("No-spend days: ").append(noSpendDays(app, name, counted(app, from, user), to)).append('\n');
        return sb.toString().trim();
    }

    private static LocalDate lastDay(LedgerApp app, YearMonth month) {
        LocalDate end = month.atEndOfMonth();
        LocalDate today = app.today();
        return YearMonth.from(today).equals(month) && today.isBefore(end) ? today : end;
    }

    public static String monthlyReport(LedgerApp app, User user, YearMonth month, String note, String noteSource) {
        LocalDate from = month.atDay(1);
        LocalDate to = lastDay(app, month);
        StringBuilder sb = new StringBuilder();
        sb.append(ConsoleUI.rule('=')).append('\n');
        sb.append(" CATATLAH monthly report: ").append(MONTH.format(month)).append(" | ")
                .append(user.getUsername()).append('\n');
        sb.append(" Covers ").append(from).append(" to ").append(to).append(", made ").append(app.today()).append('\n');
        sb.append(ConsoleUI.rule('=')).append('\n');
        period(sb, app, user, from, to, true);
        if (note != null && !note.isBlank()) {
            sb.append('\n').append(" Note (").append(noteSource.equals("AI") ? "written by AI, figures checked"
                    : "written by the program").append("):\n");
            for (String part : ConsoleUI.wrap(note.replace('\n', ' '), ConsoleUI.WIDTH - 4)) {
                sb.append("   ").append(part).append('\n');
            }
        }
        sb.append(ConsoleUI.rule('=')).append('\n');
        return sb.toString();
    }

    /** A report for the week that starts on Monday and runs through the day asked for. */
    public static String weeklyReport(LedgerApp app, User user, LocalDate monday, LocalDate through) {
        StringBuilder sb = new StringBuilder();
        sb.append(ConsoleUI.rule('=')).append('\n');
        sb.append(" CATATLAH weekly report: week of ").append(monday).append(" | ")
                .append(user.getUsername()).append('\n');
        sb.append(" Covers ").append(monday).append(" to ").append(through).append(", made ")
                .append(app.today()).append('\n');
        sb.append(ConsoleUI.rule('=')).append('\n');
        period(sb, app, user, monday, through, false);
        sb.append(ConsoleUI.rule('=')).append('\n');
        return sb.toString();
    }

    private static void period(StringBuilder sb, LedgerApp app, User user, LocalDate from, LocalDate to,
            boolean withBudget) {
        String name = user.getUsername();
        long spent = app.getLedger().spent(name, from, to);
        long received = app.getLedger().received(name, from, to);
        CategoryTotals cats = CategoryTotals.of(app.getLedger(), name, from, to);
        Profile p = app.getProfiles().forUser(name);

        sb.append(line("Money in", MoneyUtil.format(received)));
        sb.append(line("Money out", MoneyUtil.format(spent)));
        sb.append(line("Net", MoneyUtil.format(received - spent)));
        if (withBudget && p.getMonthlyBudgetSen() > 0) {
            long left = p.getMonthlyBudgetSen() - spent;
            sb.append(line("Budget", MoneyUtil.format(p.getMonthlyBudgetSen())));
            sb.append(line(left >= 0 ? "Budget left" : "Over budget by", MoneyUtil.format(Math.abs(left))));
        }
        sb.append(line("No-spend days", Integer.toString(noSpendDays(app, name, counted(app, from, user), to))));
        sb.append('\n').append(" Spending by category\n");
        if (cats.size() == 0) {
            sb.append("   (no spending recorded)\n");
        }
        for (int i = 0; i < cats.size(); i++) {
            int pct = cats.percent(i);
            sb.append("   ").append(ConsoleUI.pad(cats.name(i), 14)).append(ConsoleUI.pad(MoneyUtil.format(cats.total(i)), 15))
                    .append(ConsoleUI.pad(pct + "%", 5)).append(bar(pct)).append('\n');
        }
        LedgerRecord biggest = null;
        LedgerRecord[] rows = app.getLedger().search(name, "", "", from, to);
        for (LedgerRecord r : rows) {
            if (r.isSpending() && (biggest == null || r.getAmountSen() > biggest.getAmountSen())) {
                biggest = r;
            }
        }
        if (biggest != null) {
            sb.append('\n').append(" Biggest expense: ").append(biggest.getDescription()).append(", ")
                    .append(MoneyUtil.format(biggest.getAmountSen())).append(" on ").append(biggest.getDate()).append('\n');
        }
        long owed = app.getReceivables().openTotal(name);
        if (owed > 0) {
            sb.append(" Friends still owe you: ").append(MoneyUtil.format(owed)).append('\n');
        }
        long due = app.getInstalments().unpaidDueBy(name, app.today().plusDays(30));
        if (due > 0) {
            sb.append(" Instalments due in the next 30 days: ").append(MoneyUtil.format(due)).append('\n');
        }
        sb.append('\n').append(" Entries\n");
        for (LedgerRecord r : rows) {
            sb.append("  ").append(r.describe()).append('\n');
        }
    }

    /** The shareable card for one week; no ringgit amounts, so it is safe to post. */
    public static String weekWrap(LedgerApp app, User user, LocalDate monday, LocalDate through) {
        String name = user.getUsername();
        CategoryTotals cats = CategoryTotals.of(app.getLedger(), name, monday, through);
        long spent = cats.grandTotal();
        int noSpend = noSpendDays(app, name, counted(app, monday, user), through);
        int streak = longestNoSpendStreak(app, name, counted(app, monday, user), through);
        String persona = persona(cats, noSpend, spent, 0);
        int entries = app.getLedger().search(name, "", "", monday, through).length;

        int w = 44;
        StringBuilder sb = new StringBuilder();
        sb.append("+").append("-".repeat(w)).append("+\n");
        sb.append(card("CATATLAH  SPEND WRAP", w));
        sb.append(card(monday + " to " + through, w));
        sb.append(card("", w));
        sb.append(card("I am a...", w));
        sb.append(card(">> " + persona.toUpperCase() + " <<", w));
        sb.append(card("", w));
        for (int i = 0; i < cats.size() && i < 3; i++) {
            int pct = cats.percent(i);
            sb.append(card(ConsoleUI.pad(cats.name(i), 14) + ConsoleUI.pad(pct + "%", 5) + bar(pct), w));
        }
        sb.append(card("", w));
        sb.append(card(noSpend + " no-spend days, best streak " + streak, w));
        sb.append(card(entries + (entries == 1 ? " line" : " lines") + " written in my ledger", w));
        sb.append(card("", w));
        sb.append(card("#CatatLah  #SpendWrap", w));
        sb.append("+").append("-".repeat(w)).append("+\n");
        sb.append("(No ringgit amounts on this card, so it is safe to share.)\n");
        return sb.toString();
    }

    private static String line(String label, String value) {
        return "   " + ConsoleUI.pad(label, 22) + value + "\n";
    }

    static String bar(int percent) {
        return "#".repeat(Math.max(0, Math.min(20, percent / 5)));
    }

    /**
     * Days before the user started their ledger (account created, or an earlier back-dated entry)
     * are not counted as no-spend days.
     */
    private static LocalDate counted(LedgerApp app, LocalDate from, User user) {
        LocalDate start = user.getCreated();
        Ledger ledger = app.getLedger();
        for (int i = 0; i < ledger.size(); i++) {
            LedgerRecord r = ledger.get(i);
            if (r.getUsername().equals(user.getUsername()) && r.getDate().isBefore(start)) {
                start = r.getDate();
            }
        }
        return start.isAfter(from) ? start : from;
    }

    static int noSpendDays(LedgerApp app, String username, LocalDate from, LocalDate to) {
        int days = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (app.getLedger().spent(username, d, d) == 0) {
                days++;
            }
        }
        return days;
    }

    static int longestNoSpendStreak(LedgerApp app, String username, LocalDate from, LocalDate to) {
        int best = 0;
        int run = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (app.getLedger().spent(username, d, d) == 0) {
                run++;
                best = Math.max(best, run);
            } else {
                run = 0;
            }
        }
        return best;
    }

    /** A playful name for the month, decided by rules from the user's own spending. */
    public static String persona(CategoryTotals cats, int noSpendDays, long spent, long budget) {
        if (cats.size() == 0) {
            return "Blank Page";
        }
        if (noSpendDays >= 10) {
            return "Quiet Week Saver";
        }
        if (budget > 0 && spent * 100 <= budget * 80) {
            return "Budget Keeper";
        }
        String top = cats.name(0);
        int share = cats.percent(0);
        if (share >= 40) {
            switch (top) {
                case "Food":
                    return "Mamak Regular";
                case "Transport":
                    return "Grab Commander";
                case "Shopping":
                    return "Cart Collector";
                case "Entertainment":
                    return "Weekend Hero";
                case "Study":
                    return "Book Hoarder";
                default:
                    break;
            }
        }
        return "Steady Scribe";
    }

    /**
     * The shareable card. It shows shares and habits, never ringgit amounts, so it is safe to post.
     */
    public static String spendWrap(LedgerApp app, User user, YearMonth month) {
        String name = user.getUsername();
        LocalDate from = month.atDay(1);
        LocalDate to = lastDay(app, month);
        CategoryTotals cats = CategoryTotals.of(app.getLedger(), name, from, to);
        long spent = cats.grandTotal();
        int noSpend = noSpendDays(app, name, counted(app, from, user), to);
        int streak = longestNoSpendStreak(app, name, counted(app, from, user), to);
        long budget = app.getProfiles().forUser(name).getMonthlyBudgetSen();
        String persona = persona(cats, noSpend, spent, budget);
        int entries = app.getLedger().search(name, "", "", from, to).length;

        int w = 44;
        StringBuilder sb = new StringBuilder();
        sb.append("+").append("-".repeat(w)).append("+\n");
        sb.append(card("CATATLAH  SPEND WRAP", w));
        sb.append(card(MONTH.format(month).toUpperCase(), w));
        sb.append(card("", w));
        sb.append(card("I am a...", w));
        sb.append(card(">> " + persona.toUpperCase() + " <<", w));
        sb.append(card("", w));
        for (int i = 0; i < cats.size() && i < 3; i++) {
            int pct = cats.percent(i);
            sb.append(card(ConsoleUI.pad(cats.name(i), 14) + ConsoleUI.pad(pct + "%", 5) + bar(pct), w));
        }
        sb.append(card("", w));
        sb.append(card(noSpend + " no-spend days, best streak " + streak, w));
        sb.append(card(entries + (entries == 1 ? " line" : " lines") + " written in my ledger", w));
        if (budget > 0) {
            sb.append(card(spent <= budget ? "Stayed inside my budget" : "Went past my budget (next month!)", w));
        }
        sb.append(card("", w));
        sb.append(card("#CatatLah  #SpendWrap", w));
        sb.append("+").append("-".repeat(w)).append("+\n");
        sb.append("(No ringgit amounts on this card, so it is safe to share.)\n");
        return sb.toString();
    }

    private static String card(String text, int width) {
        String t = ConsoleUI.fit(text, width - 2);
        int left = (width - t.length()) / 2;
        return "|" + ConsoleUI.spaces(left) + t + ConsoleUI.spaces(width - left - t.length()) + "|\n";
    }
}
