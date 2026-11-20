package catatlah.agent;

import catatlah.core.Money;

import java.util.Locale;
import java.util.Set;

/**
 * Checks everything the model proposes before it can touch the ledger:
 * bounded amounts, cleaned text, safe ledger names and an allow-list of local settings.
 */
public final class Guard {

    public static final long MAX_AMOUNT_SEN = 1_000_000_000L; // RM10,000,000
    public static final int MAX_DESCRIPTION = 120;
    public static final int MAX_LEDGER_NAME = 40;
    public static final int MAX_ACTIONS_PER_TURN = 12;

    private static final Set<String> WRITABLE_SETTINGS = Set.of(
            "monthly_budget", "goal_title", "goal_target", "goal_deadline", "cash_on_hand",
            "payday_day", "currency", "cover_title", "cover_subtitle", "cover_monogram");

    private Guard() {}

    public static boolean isValidAmount(Money m) {
        return m != null && m.isPositive() && m.sen() <= MAX_AMOUNT_SEN;
    }

    /**
     * Removes control characters, collapses whitespace, defuses agent-tag syntax so stored text can never be
     * replayed as an instruction, and limits the length.
     */
    public static String cleanText(String raw, int maxLength) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        raw.codePoints().forEach(cp -> {
            if (cp == '\n' || cp == '\r' || cp == '\t') {
                sb.append(' ');
            } else if (!Character.isISOControl(cp)) {
                sb.appendCodePoint(cp);
            }
        });
        String text = sb.toString()
                .replace("[[", "[ [")
                .replace("]]", "] ]")
                .replaceAll("(?i)agent_action", "agent-action")
                .replaceAll("\\s{2,}", " ")
                .trim();
        if (text.codePointCount(0, text.length()) > maxLength) {
            text = text.substring(0, text.offsetByCodePoints(0, maxLength)).trim();
        }
        return text;
    }

    /** Letters, digits, spaces and a few punctuation marks only. Returns null when nothing usable is left. */
    public static String cleanLedgerName(String raw) {
        String text = cleanText(raw, MAX_LEDGER_NAME);
        StringBuilder sb = new StringBuilder();
        text.codePoints().forEach(cp -> {
            if (Character.isLetterOrDigit(cp) || " _-&'.()".indexOf(cp) >= 0) {
                sb.appendCodePoint(cp);
            }
        });
        String name = sb.toString().trim();
        return name.isEmpty() ? null : name;
    }

    /** Identity, tokens and gateway addresses are never writable by the agent. */
    public static boolean isWritableSetting(String key) {
        if (key == null) {
            return false;
        }
        String k = key.trim().toLowerCase(Locale.ROOT);
        return WRITABLE_SETTINGS.contains(k);
    }
}
