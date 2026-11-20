package catatlah;

/**
 * Builds JSON replies by hand, with no library:
 * new JsonWriter().object().field("ok", true).name("items").array()...end().end().toString()
 */
public final class JsonWriter {

    private final StringBuilder sb = new StringBuilder();
    private final char[] open = new char[32];
    private final boolean[] needComma = new boolean[32];
    private int depth = 0;
    private boolean afterName = false;

    public JsonWriter object() {
        return start('{');
    }

    public JsonWriter array() {
        return start('[');
    }

    private JsonWriter start(char c) {
        before();
        sb.append(c);
        depth++;
        open[depth] = c;
        needComma[depth] = false;
        return this;
    }

    public JsonWriter end() {
        sb.append(open[depth] == '{' ? '}' : ']');
        depth--;
        return this;
    }

    public JsonWriter name(String name) {
        comma();
        sb.append(JsonText.quote(name)).append(':');
        afterName = true;
        return this;
    }

    public JsonWriter value(String s) {
        before();
        sb.append(s == null ? "null" : JsonText.quote(s));
        return this;
    }

    public JsonWriter value(long n) {
        before();
        sb.append(n);
        return this;
    }

    public JsonWriter value(boolean b) {
        before();
        sb.append(b);
        return this;
    }

    public JsonWriter field(String name, String value) {
        return name(name).value(value);
    }

    public JsonWriter field(String name, long value) {
        return name(name).value(value);
    }

    public JsonWriter field(String name, boolean value) {
        return name(name).value(value);
    }

    /** A money field as both sen and formatted text: "spent":{"sen":1250,"text":"RM 12.50"}. */
    public JsonWriter money(String name, long sen) {
        return name(name).object().field("sen", sen).field("text", MoneyUtil.format(sen)).end();
    }

    public JsonWriter strings(String name, String[] values) {
        name(name).array();
        for (String v : values) {
            value(v);
        }
        return end();
    }

    private void before() {
        if (afterName) {
            afterName = false;
            return;
        }
        comma();
    }

    private void comma() {
        if (needComma[depth]) {
            sb.append(',');
        }
        needComma[depth] = true;
    }

    @Override
    public String toString() {
        return sb.toString();
    }
}
