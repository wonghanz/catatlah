package catatlah;

/**
 * Cleans text typed by the user or written by the AI before it is stored or sent to the AI:
 * control characters removed, whitespace collapsed, length limited, and the action syntax
 * defused so stored text can never be read back as an instruction.
 */
public final class Sanitizer {

    private Sanitizer() {
    }

    public static String clean(String raw, int maxLength) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t') {
                sb.append(' ');
            } else if (!Character.isISOControl(c)) {
                sb.append(c);
            }
        }
        String text = sb.toString().replace("ACTION:", "ACTION -").replace("action:", "action -")
                .replaceAll("\\s{2,}", " ").trim();
        if (text.length() > maxLength) {
            text = text.substring(0, maxLength).trim();
        }
        return text;
    }

    /** Like clean, but keeps line breaks (for showing AI replies). At most 8 lines. */
    public static String cleanKeepLines(String raw, int maxLength) {
        if (raw == null) {
            return "";
        }
        String[] lines = raw.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        int kept = 0;
        for (String line : lines) {
            String t = clean(line.replace("**", "").replace("__", ""), maxLength);
            if (t.isEmpty() || kept == 8) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(t);
            kept++;
        }
        String text = sb.toString();
        return text.length() > maxLength ? text.substring(0, maxLength).trim() : text;
    }
}
