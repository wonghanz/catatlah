package catatlah.core;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Minimal JSON reader and writer with no dependencies.
 * Objects become {@code LinkedHashMap<String,Object>}, arrays {@code ArrayList<Object>},
 * numbers {@code BigDecimal}. {@link #parseMany} tolerates concatenated values such as
 * {@code {...}{...}}, which some api2 replies contain.
 */
public final class Json {

    private final String src;
    private int pos;
    private int depth;
    private static final int MAX_DEPTH = 64;

    private Json(String src) {
        this.src = src;
    }

    // ---------------------------------------------------------------- reading

    public static Object parse(String text) {
        Json reader = new Json(text);
        reader.skipWs();
        Object value = reader.readValue();
        reader.skipWs();
        if (reader.pos != reader.src.length()) {
            throw reader.error("Unexpected trailing content");
        }
        return value;
    }

    /** Parses one or more JSON values written back to back, with optional commas or whitespace between. */
    public static List<Object> parseMany(String text) {
        Json reader = new Json(text);
        List<Object> values = new ArrayList<>();
        reader.skipWs();
        while (reader.pos < reader.src.length()) {
            values.add(reader.readValue());
            reader.skipWs();
            if (reader.pos < reader.src.length() && reader.src.charAt(reader.pos) == ',') {
                reader.pos++;
                reader.skipWs();
            }
        }
        return values;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object value = parse(text);
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException("Expected a JSON object");
        }
        return (Map<String, Object>) value;
    }

    private Object readValue() {
        if (pos >= src.length()) {
            throw error("Unexpected end of input");
        }
        char c = src.charAt(pos);
        switch (c) {
            case '{':
                return readObject();
            case '[':
                return readArray();
            case '"':
                return readString();
            case 't':
                expectWord("true");
                return Boolean.TRUE;
            case 'f':
                expectWord("false");
                return Boolean.FALSE;
            case 'n':
                expectWord("null");
                return null;
            default:
                if (c == '-' || (c >= '0' && c <= '9')) {
                    return readNumber();
                }
                throw error("Unexpected character '" + c + "'");
        }
    }

    private Map<String, Object> readObject() {
        enter();
        pos++; // {
        Map<String, Object> map = new LinkedHashMap<>();
        skipWs();
        if (peek() == '}') {
            pos++;
            depth--;
            return map;
        }
        while (true) {
            skipWs();
            if (peek() != '"') {
                throw error("Expected a key");
            }
            String key = readString();
            skipWs();
            if (peek() != ':') {
                throw error("Expected ':'");
            }
            pos++;
            skipWs();
            // Duplicate keys: the later value is kept under a suffixed key so nothing is lost silently.
            String finalKey = key;
            int n = 2;
            while (map.containsKey(finalKey)) {
                finalKey = key + "#" + n++;
            }
            map.put(finalKey, readValue());
            skipWs();
            char c = peek();
            if (c == ',') {
                pos++;
            } else if (c == '}') {
                pos++;
                depth--;
                return map;
            } else {
                throw error("Expected ',' or '}'");
            }
        }
    }

    private List<Object> readArray() {
        enter();
        pos++; // [
        List<Object> list = new ArrayList<>();
        skipWs();
        if (peek() == ']') {
            pos++;
            depth--;
            return list;
        }
        while (true) {
            skipWs();
            list.add(readValue());
            skipWs();
            char c = peek();
            if (c == ',') {
                pos++;
            } else if (c == ']') {
                pos++;
                depth--;
                return list;
            } else {
                throw error("Expected ',' or ']'");
            }
        }
    }

    private String readString() {
        pos++; // opening quote
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (pos >= src.length()) {
                throw error("Unterminated string");
            }
            char c = src.charAt(pos++);
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\') {
                if (pos >= src.length()) {
                    throw error("Bad escape");
                }
                char e = src.charAt(pos++);
                switch (e) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (pos + 4 > src.length()) {
                            throw error("Bad unicode escape");
                        }
                        try {
                            sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
                        } catch (NumberFormatException ex) {
                            throw error("Bad unicode escape");
                        }
                        pos += 4;
                        break;
                    default:
                        throw error("Bad escape \\" + e);
                }
            } else if (c < 0x20) {
                throw error("Control character in string");
            } else {
                sb.append(c);
            }
        }
    }

    private BigDecimal readNumber() {
        int start = pos;
        if (peek() == '-') {
            pos++;
        }
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if ((c >= '0' && c <= '9') || c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                pos++;
            } else {
                break;
            }
        }
        try {
            return new BigDecimal(src.substring(start, pos));
        } catch (NumberFormatException e) {
            throw error("Bad number");
        }
    }

    private void expectWord(String word) {
        if (!src.startsWith(word, pos)) {
            throw error("Expected " + word);
        }
        pos += word.length();
    }

    private void enter() {
        if (++depth > MAX_DEPTH) {
            throw error("Nesting too deep");
        }
    }

    private char peek() {
        return pos < src.length() ? src.charAt(pos) : '\0';
    }

    private void skipWs() {
        while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
            pos++;
        }
    }

    private IllegalArgumentException error(String message) {
        return new IllegalArgumentException(message + " at position " + pos);
    }

    // ---------------------------------------------------------------- writing

    public static String write(Object value) {
        StringBuilder sb = new StringBuilder();
        writeValue(sb, value, false);
        return sb.toString();
    }

    /** Sorted keys, used wherever a stable byte representation is hashed. */
    public static String writeCanonical(Object value) {
        StringBuilder sb = new StringBuilder();
        writeValue(sb, value, true);
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void writeValue(StringBuilder sb, Object value, boolean sorted) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String s) {
            writeString(sb, s);
        } else if (value instanceof Boolean b) {
            sb.append(b);
        } else if (value instanceof BigDecimal d) {
            sb.append(d.toPlainString());
        } else if (value instanceof Double d) {
            if (d.isNaN() || d.isInfinite()) {
                throw new IllegalArgumentException("Non-finite number");
            }
            sb.append(BigDecimal.valueOf(d).stripTrailingZeros().toPlainString());
        } else if (value instanceof Float f) {
            writeValue(sb, (double) f, sorted);
        } else if (value instanceof Number n) {
            sb.append(n.toString());
        } else if (value instanceof Money m) {
            sb.append(m.toDecimal().toPlainString());
        } else if (value instanceof Map<?, ?> map) {
            Map<String, Object> entries = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                entries.put(String.valueOf(e.getKey()), e.getValue());
            }
            if (sorted) {
                entries = new TreeMap<>(entries);
            }
            sb.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> e : entries.entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                writeString(sb, e.getKey());
                sb.append(':');
                writeValue(sb, e.getValue(), sorted);
            }
            sb.append('}');
        } else if (value instanceof Collection<?> list) {
            sb.append('[');
            boolean first = true;
            for (Object item : list) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                writeValue(sb, item, sorted);
            }
            sb.append(']');
        } else if (value instanceof Enum<?> e) {
            writeString(sb, e.name());
        } else {
            writeString(sb, value.toString());
        }
    }

    private static void writeString(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20 || c == ' ' || c == ' ' || c == '<' || c == '>') {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
    }

    // ---------------------------------------------------------------- lenient accessors

    /** Text value; numbers are accepted and converted ("id": 42 becomes "42"). */
    public static String str(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof BigDecimal d) {
            return d.stripTrailingZeros().toPlainString();
        }
        return v instanceof String s ? s : String.valueOf(v);
    }

    /** Decimal value; strings such as "18.50" are accepted. Returns null when absent or not numeric. */
    public static BigDecimal dec(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v instanceof BigDecimal d) {
            return d;
        }
        if (v instanceof Double || v instanceof Float) {
            double x = ((Number) v).doubleValue();
            return Double.isFinite(x) ? BigDecimal.valueOf(x) : null;
        }
        if (v instanceof Number n) {
            // Integer, Long, Short, Byte, BigInteger: values built in-process, not parsed from text.
            return new BigDecimal(n.toString());
        }
        if (v instanceof String s) {
            String cleaned = s.replace(",", "").replaceFirst("(?i)^\\s*(rm|myr)\\s*", "").trim();
            if (cleaned.matches("-?\\d+(\\.\\d+)?")) {
                return new BigDecimal(cleaned);
            }
        }
        return null;
    }

    public static Integer integer(Map<String, Object> map, String key) {
        BigDecimal d = dec(map, key);
        if (d == null) {
            return null;
        }
        try {
            return d.intValueExact();
        } catch (ArithmeticException e) {
            return null;
        }
    }

    public static Boolean bool(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof String s) {
            if (s.equalsIgnoreCase("true") || s.equals("1") || s.equalsIgnoreCase("yes")) {
                return true;
            }
            if (s.equalsIgnoreCase("false") || s.equals("0") || s.equalsIgnoreCase("no")) {
                return false;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> arr(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof List ? (List<Object>) v : null;
    }

    /** Small builder for response maps. */
    public static Map<String, Object> map(Object... keyValues) {
        if (keyValues.length % 2 != 0) {
            throw new IllegalArgumentException("Odd number of arguments");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            m.put((String) keyValues[i], keyValues[i + 1]);
        }
        return m;
    }
}
