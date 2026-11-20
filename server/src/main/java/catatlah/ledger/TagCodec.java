package catatlah.ledger;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * api2 descriptions carry tags in front of the text: {@code [MYR] [Category: Dining] Lunch}.
 * This class splits them into columns and writes them back in the same format.
 */
public final class TagCodec {

    public record Tagged(String currency, String category, String text) {}

    private static final Pattern LEADING_TAGS = Pattern.compile("^(\\s*\\[[^\\]]*\\])+");
    private static final Pattern ONE_TAG = Pattern.compile("\\[([^\\]]*)\\]");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

    private TagCodec() {}

    public static Tagged decode(String raw) {
        if (raw == null) {
            return new Tagged(null, null, "Entry");
        }
        Matcher lead = LEADING_TAGS.matcher(raw);
        if (!lead.find()) {
            String text = raw.trim();
            return new Tagged(null, null, text.isEmpty() ? "Entry" : text);
        }
        String tags = lead.group();
        String text = raw.substring(lead.end()).trim();
        String currency = null;
        String category = null;
        Matcher one = ONE_TAG.matcher(tags);
        while (one.find()) {
            String inner = one.group(1).trim();
            if (CURRENCY.matcher(inner).matches()) {
                currency = inner;
            } else if (inner.regionMatches(true, 0, "Category:", 0, 9)) {
                String value = inner.substring(9).trim();
                category = value.isEmpty() ? null : value;
            }
        }
        return new Tagged(currency, category, text.isEmpty() ? "Entry" : text);
    }

    public static String encode(String currency, String category, String text) {
        StringBuilder sb = new StringBuilder();
        if (currency != null) {
            sb.append('[').append(currency).append("] ");
        }
        if (category != null && !category.isBlank()) {
            sb.append("[Category: ").append(category.replace("]", "")).append("] ");
        }
        sb.append(text == null ? "" : text.replace("[", "(").replace("]", ")"));
        return sb.toString().trim();
    }
}
