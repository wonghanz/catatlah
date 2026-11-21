package catatlah;

/**
 * Reads and writes one line of a .txt data file. Fields are separated by '|'.
 * A '|' inside a field is written as "\p", a backslash as "\\" and a new line as "\n",
 * so a description can never break the file format.
 */
public final class TxtCodec {

    private TxtCodec() {
    }

    /**
     * Drops a UTF-8 byte-order mark. Notepad and PowerShell write one in front of the first line, and
     * without this the first key becomes "\uFEFFAI_API_KEY" and the first record id "\uFEFFE00001".
     */
    public static String stripBom(String text) {
        if (text != null && !text.isEmpty() && text.charAt(0) == '\uFEFF') {
            return text.substring(1);
        }
        return text;
    }

    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '|') {
                sb.append("\\p");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c != '\r') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String unescape(String value) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char next = value.charAt(i + 1);
                if (next == 'p') {
                    sb.append('|');
                } else if (next == 'n') {
                    sb.append('\n');
                } else {
                    sb.append(next);
                }
                i++;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Joins fields into one line, escaping each. */
    public static String join(String[] fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                sb.append('|');
            }
            sb.append(escape(fields[i]));
        }
        return sb.toString();
    }

    /** Splits a line on unescaped '|' and unescapes each field. */
    public static String[] split(String line) {
        line = stripBom(line);
        int count = 1;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '|') {
                count++;
            }
        }
        String[] fields = new String[count];
        int field = 0;
        int start = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '|') {
                fields[field++] = unescape(line.substring(start, i));
                start = i + 1;
            }
        }
        fields[field] = unescape(line.substring(start));
        return fields;
    }
}
