package catatlah;

import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Short, fixed answers to the three questions the Ask page offers: spending in
 * one category this month, the budget left, and what is due before payday.
 * Each answer carries a note in JSON that tells the page which entries to open,
 * so the answer stays true to the ledger without calling the AI.
 */
final class LedgerAnswers {

    private static final Companion.Proposal[] NO_PROPOSALS = new Companion.Proposal[0];

    private static final Pattern SPENDING = Pattern.compile(
            "(?i)^(food|transport|shopping|bills|study|entertainment|other)(?:\\s+spending)?\\s+this\\s+month$");
    private static final Pattern BUDGET = Pattern.compile("(?i)^budget\\s+left\\s+this\\s+month$");
    private static final Pattern PAYDAY = Pattern.compile("(?i)^due\\s+before\\s+payday$");

    private LedgerAnswers() {
    }

    /** A reply when the question is one of the three, otherwise null. */
    static Companion.Reply match(LedgerApp app, User user, LocalDate today, String question) {
        String said = question == null ? "" : question.trim();
        Matcher spending = SPENDING.matcher(said);
        if (spending.matches()) {
            return spending(app, user, today, spending.group(1));
        }
        if (BUDGET.matcher(said).matches()) {
            return budget(app, user, today);
        }
        if (PAYDAY.matcher(said).matches()) {
            return payday(app, user, today);
        }
        return null;
    }

    private static Companion.Reply spending(LedgerApp app, User user, LocalDate today, String category) {
        String name = user.getUsername();
        LocalDate from = today.withDayOfMonth(1);
        LocalDate to = today.withDayOfMonth(today.lengthOfMonth());
        long total = 0;
        int count = 0;
        for (LedgerRecord record : app.getLedger().search(name, "", from, to)) {
            if (record.isSpending() && category.equalsIgnoreCase(record.extraField())) {
                total += record.getAmountSen();
                count++;
            }
        }
        String text = MoneyUtil.format(total) + " spent on " + category.toLowerCase(Locale.ROOT);
        String note = "{\"action\":\"entries\",\"detail\":\"" + count + (count == 1 ? " entry" : " entries")
                + "\",\"from\":\"" + from + "\",\"to\":\"" + to + "\",\"category\":\"" + category + "\"}";
        return new Companion.Reply(text, "LEDGER", note, NO_PROPOSALS);
    }

    private static Companion.Reply budget(LedgerApp app, User user, LocalDate today) {
        String name = user.getUsername();
        LocalDate from = today.withDayOfMonth(1);
        long budgetSen = app.getProfiles().forUser(name).getMonthlyBudgetSen();
        long spent = app.getLedger().spent(name, from, today);
        long left = budgetSen - spent;
        String text = left >= 0
                ? MoneyUtil.format(left) + " left in your budget"
                : MoneyUtil.format(-left) + " over your budget";
        String note = "{\"action\":\"entries\",\"detail\":\"" + MoneyUtil.format(spent) + " spent of "
                + MoneyUtil.format(budgetSen) + "\",\"from\":\"" + from + "\",\"to\":\"" + today
                + "\",\"category\":\"\"}";
        return new Companion.Reply(text, "LEDGER", note, NO_PROPOSALS);
    }

    private static Companion.Reply payday(LedgerApp app, User user, LocalDate today) {
        LedgerApp.DailyAllowance room = app.dailyAllowance(user, today);
        String text = MoneyUtil.format(room.due()) + " due by payday";
        String note = "{\"action\":\"instalments\",\"to\":\"" + room.until()
                + "\",\"detail\":\"Unpaid instalments, including overdue payments\"}";
        return new Companion.Reply(text, "LEDGER", note, NO_PROPOSALS);
    }
}
