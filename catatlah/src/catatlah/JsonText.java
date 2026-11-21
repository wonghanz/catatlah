package catatlah;

/**
 * The little JSON the AI calls need, without a library: strings are escaped by hand when the
 * request is built, and values are found in the reply with indexOf and substring.
 */
public final class JsonText {

    private JsonText() {
    }

    /** A JSON string literal, quotes included. */
    public static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        String hex = Integer.toHexString(c);
                        sb.append("\\u");
                        for (int k = hex.length(); k < 4; k++) {
                            sb.append('0');
                        }
                        sb.append(hex);
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }

    /**
     * Finds "key": "value" at or after position from and returns the unescaped value,
     * or null when the key is missing or its value is not a string.
     */
    public static String stringValue(String json, String key, int from) {
        if (json == null || from < 0) {
            return null;
        }
        String needle = "\"" + key + "\"";
        int at = json.indexOf(needle, from);
        while (at >= 0) {
            int colon = skipSpaces(json, at + needle.length());
            if (colon < json.length() && json.charAt(colon) == ':') {
                int start = skipSpaces(json, colon + 1);
                if (start < json.length() && json.charAt(start) == '"') {
                    int end = endOfString(json, start + 1);
                    if (end < 0) {
                        return null;
                    }
                    return unescape(json.substring(start + 1, end));
                }
                return null;
            }
            at = json.indexOf(needle, at + 1);
        }
        return null;
    }

    /**
     * Finds "key": 0.95 at or after position from and returns its numeric value,
     * or -1 when the key is missing or not a valid number.
     */
    public static double doubleValue(String json, String key, int from) {
        if (json == null || from < 0) {
            return -1;
        }
        String needle = "\"" + key + "\"";
        int at = json.indexOf(needle, from);
        while (at >= 0) {
            int colon = skipSpaces(json, at + needle.length());
            if (colon < json.length() && json.charAt(colon) == ':') {
                int start = skipSpaces(json, colon + 1);
                int end = start;
                while (end < json.length()) {
                    char c = json.charAt(end);
                    if ((c >= '0' && c <= '9') || c == '.' || c == '-' || c == '+' || c == 'e' || c == 'E') {
                        end++;
                    } else {
                        break;
                    }
                }
                if (end == start) {
                    return -1;
                }
                try {
                    return Double.parseDouble(json.substring(start, end));
                } catch (NumberFormatException e) {
                    return -1;
                }
            }
            at = json.indexOf(needle, at + 1);
        }
        return -1;
    }

    /**
     * Reads a flat JSON object such as {"amount":"12.50","date":"2026-11-20","save":true} into two
     * parallel arrays: result[0] holds the keys, result[1] the values as text. Nested objects or arrays
     * are refused (the web page only sends flat objects). Returns null when the text is not such an object.
     */
    public static String[][] parseFlat(String json) {
        if (json == null) {
            return null;
        }
        String s = json.trim();
        if (s.length() < 2 || s.charAt(0) != '{' || s.charAt(s.length() - 1) != '}') {
            return null;
        }
        String[] keys = new String[8];
        String[] values = new String[8];
        int count = 0;
        int i = skipSpaces(s, 1);
        if (i == s.length() - 1) {
            return new String[][]{new String[0], new String[0]};
        }
        while (i < s.length()) {
            if (s.charAt(i) != '"') {
                return null;
            }
            int keyEnd = endOfString(s, i + 1);
            if (keyEnd < 0) {
                return null;
            }
            String key = unescape(s.substring(i + 1, keyEnd));
            i = skipSpaces(s, keyEnd + 1);
            if (i >= s.length() || s.charAt(i) != ':') {
                return null;
            }
            i = skipSpaces(s, i + 1);
            if (i >= s.length()) {
                return null;
            }
            String value;
            char c = s.charAt(i);
            if (c == '"') {
                int end = endOfString(s, i + 1);
                if (end < 0) {
                    return null;
                }
                value = unescape(s.substring(i + 1, end));
                i = end + 1;
            } else if (c == '{' || c == '[') {
                return null;
            } else {
                int end = i;
                while (end < s.length() && s.charAt(end) != ',' && s.charAt(end) != '}') {
                    end++;
                }
                value = s.substring(i, end).trim();
                if (value.equals("null")) {
                    value = "";
                }
                i = end;
            }
            if (count == keys.length) {
                String[] k2 = new String[keys.length * 2];
                String[] v2 = new String[values.length * 2];
                for (int k = 0; k < count; k++) {
                    k2[k] = keys[k];
                    v2[k] = values[k];
                }
                keys = k2;
                values = v2;
            }
            keys[count] = key;
            values[count] = value;
            count++;
            i = skipSpaces(s, i);
            if (i >= s.length()) {
                return null;
            }
            if (s.charAt(i) == '}') {
                if (skipSpaces(s, i + 1) != s.length()) {
                    return null;
                }
                break;
            }
            if (s.charAt(i) != ',') {
                return null;
            }
            i = skipSpaces(s, i + 1);
        }
        String[] k = new String[count];
        String[] v = new String[count];
        for (int n = 0; n < count; n++) {
            k[n] = keys[n];
            v[n] = values[n];
        }
        return new String[][]{k, v};
    }

    /** Position of "key" (with its quotes) at or after from, or -1. */
    public static int indexOfKey(String json, String key, int from) {
        return json == null ? -1 : json.indexOf("\"" + key + "\"", Math.max(0, from));
    }

    private static int skipSpaces(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return i;
    }

    /** Index of the closing quote of a string that starts at i, or -1. */
    private static int endOfString(String s, int i) {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\') {
                i += 2;
            } else if (c == '"') {
                return i;
            } else {
                i++;
            }
        }
        return -1;
    }

    static String unescape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                sb.append(c);
                continue;
            }
            char n = s.charAt(++i);
            switch (n) {
                case 'n':
                    sb.append('\n');
                    break;
                case 'r':
                    sb.append('\r');
                    break;
                case 't':
                    sb.append('\t');
                    break;
                case 'b':
                    sb.append('\b');
                    break;
                case 'f':
                    sb.append('\f');
                    break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (NumberFormatException e) {
                            sb.append('?');
                        }
                    }
                    break;
                default:
                    sb.append(n);
            }
        }
        return sb.toString();
    }
}
