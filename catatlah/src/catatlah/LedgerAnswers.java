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

    private static final String[] CATEGORIES = {"Food", "Transport", "Shopping", "Bills", "Study",
        "Entertainment", "Other"};

    private static final Pattern SPENDING_TOTAL = Pattern.compile(
            "^how\\s+much\\s+(?:did\\s+i\\s+spend|have\\s+i\\s+spent)\\s+this\\s+month$|^spending\\s+this\\s+month$");
    private static final Pattern SPENDING_ASKED = Pattern.compile(
            "^how\\s+much\\s+(?:did\\s+i\\s+spend|have\\s+i\\s+spent)\\s+on\\s+(\\w+)\\s+this\\s+month$");
    private static final Pattern SPENDING_SAID = Pattern.compile(
            "^(\\w+)(?:\\s+spending)?\\s+this\\s+month$");
    private static final Pattern BUDGET = Pattern.compile(
            "^budget\\s+left\\s+this\\s+month$|^how\\s+much\\s+is\\s+left\\s+in\\s+my\\s+budget(?:\\s+this\\s+month)?$");
    private static final Pattern PAYDAY = Pattern.compile("^(?:payments\\s+)?due\\s+before\\s+payday$");

    private LedgerAnswers() {
    }

    /** A reply when the question is one of the three, otherwise null. */
    static Companion.Reply match(LedgerApp app, User user, LocalDate today, String question) {
        String said = asked(question);
        if (said.isEmpty()) {
            return null;
        }
        if (SPENDING_TOTAL.matcher(said).matches()) {
            return spending(app, user, today, "");
        }
        Matcher asked = SPENDING_ASKED.matcher(said);
        if (asked.matches()) {
            String category = category(asked.group(1));
            return category == null ? null : spending(app, user, today, category);
        }
        Matcher saidCategory = SPENDING_SAID.matcher(said);
        if (saidCategory.matches()) {
            String category = category(saidCategory.group(1));
            return category == null ? null : spending(app, user, today, category);
        }
        if (BUDGET.matcher(said).matches()) {
            return budget(app, user, today);
        }
        if (PAYDAY.matcher(said).matches()) {
            return payday(app, user, today);
        }
        return null;
    }

    /** The question in the shape the patterns expect: lower case, single spaces, no trailing punctuation. */
    private static String asked(String question) {
        if (question == null) {
            return "";
        }
        String said = question.trim().replaceAll("[.?!,]+$", "").trim();
        return said.replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
    }

    /** The display name of a known category, or null when the word is not one of them. */
    private static String category(String word) {
        for (String name : CATEGORIES) {
            if (name.equalsIgnoreCase(word)) {
                return name;
            }
        }
        return null;
    }

    private static Companion.Reply spending(LedgerApp app, User user, LocalDate today, String category) {
        String name = user.getUsername();
        LocalDate from = today.withDayOfMonth(1);
        LocalDate to = today.withDayOfMonth(today.lengthOfMonth());
        boolean all = category.isEmpty();
        long total = 0;
        int count = 0;
        for (LedgerRecord record : app.getLedger().search(name, "", "", from, to)) {
            if (record.isSpending() && (all || category.equalsIgnoreCase(record.extraField()))) {
                total += record.getAmountSen();
                count++;
            }
        }
        String text = all ? MoneyUtil.format(total) + " spent this month"
                : MoneyUtil.format(total) + " spent on " + category.toLowerCase(Locale.ROOT);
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
