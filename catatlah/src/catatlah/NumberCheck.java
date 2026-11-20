package catatlah;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stops the AI from inventing figures. Every number in an AI reply must also appear in the facts
 * the program gave it (or in what the user typed). If one does not, the reply is not shown and the
 * program's own text is used instead.
 */
public final class NumberCheck {

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?");
    /** Small counting words like "1 tip" or "2 steps" are always allowed. */
    private static final String[] ALWAYS_OK = {"0", "1", "2", "3"};

    private NumberCheck() {
    }

    /** All numbers in the text, normalised ("1,234.50" becomes "1234.5", "18.00" becomes "18"). */
    public static String[] numbersIn(String text) {
        String[] found = new String[8];
        int count = 0;
        Matcher m = NUMBER.matcher(text == null ? "" : text);
        while (m.find()) {
            String n = normalise(m.group());
            if (n == null) {
                continue;
            }
            if (count == found.length) {
                String[] bigger = new String[found.length * 2];
                for (int i = 0; i < count; i++) {
                    bigger[i] = found[i];
                }
                found = bigger;
            }
            found[count++] = n;
        }
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            out[i] = found[i];
        }
        return out;
    }

    static String normalise(String raw) {
        String s = raw;
        while (s.endsWith(",")) {
            s = s.substring(0, s.length() - 1);
        }
        s = s.replace(",", "");
        try {
            BigDecimal d = new BigDecimal(s).stripTrailingZeros();
            return d.toPlainString();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Numbers in aiText that are not in any of the allowed texts. Empty when the reply is safe. */
    public static String[] unknownNumbers(String aiText, String allowedText) {
        String[] said = numbersIn(aiText);
        String[] allowed = numbersIn(allowedText);
        String[] bad = new String[said.length];
        int count = 0;
        for (String n : said) {
            if (!contains(allowed, n) && !contains(ALWAYS_OK, n) && !contains(bad, n)) {
                bad[count++] = n;
            }
        }
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            out[i] = bad[i];
        }
        return out;
    }

    public static boolean isSafe(String aiText, String allowedText) {
        return unknownNumbers(aiText, allowedText).length == 0;
    }

    private static boolean contains(String[] list, String value) {
        for (String s : list) {
            if (s != null && s.equals(value)) {
                return true;
            }
        }
        return false;
    }
}
