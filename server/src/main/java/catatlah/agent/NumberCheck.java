package catatlah.agent;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every number a model writes must come from the facts the server gave it.
 * Used before showing an explanation, a chart reading or a caption (features L3, L8, L9).
 */
public final class NumberCheck {

    public record Outcome(boolean ok, List<String> unknownNumbers) {}

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?");

    private NumberCheck() {}

    public static Outcome check(String text, List<String> facts) {
        Set<BigDecimal> allowed = new HashSet<>();
        for (String fact : facts) {
            Matcher m = NUMBER.matcher(fact == null ? "" : fact);
            while (m.find()) {
                BigDecimal v = normalise(m.group());
                if (v != null) {
                    allowed.add(v);
                    if (v.signum() < 0) {
                        allowed.add(v.negate());
                    }
                }
            }
        }
        List<String> unknown = new ArrayList<>();
        Matcher m = NUMBER.matcher(text == null ? "" : text);
        while (m.find()) {
            BigDecimal v = normalise(m.group());
            if (v != null && !allowed.contains(v)) {
                unknown.add(m.group());
            }
        }
        return new Outcome(unknown.isEmpty(), unknown);
    }

    private static BigDecimal normalise(String raw) {
        String s = raw.replace(",", "");
        if (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        try {
            return new BigDecimal(s).stripTrailingZeros();
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
