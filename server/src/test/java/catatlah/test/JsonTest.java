package catatlah.test;

import catatlah.core.Json;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static catatlah.test.Check.*;

public class JsonTest {

    public void testRoundTrip() {
        String text = "{\"a\":1,\"b\":\"x\\\"y\",\"c\":[true,false,null],\"d\":{\"e\":-2.50}}";
        Map<String, Object> m = Json.parseObject(text);
        eq(new BigDecimal("1"), m.get("a"));
        eq("x\"y", m.get("b"));
        eq(List.of(true, false), ((List<?>) m.get("c")).subList(0, 2));
        eq(new BigDecimal("-2.50"), Json.obj(m, "d").get("e"));
        eq(m, Json.parseObject(Json.write(m)));
    }

    public void testWriterEscapesControlAndHtmlCharacters() {
        String out = Json.write(Json.map("t", "a\nb<script> "));
        notContains(out, "<script>");
        notContains(out, "\n");
        contains(out, "\\u003cscript\\u003e");
        eq("a\nb<script> ", Json.parseObject(out).get("t"));
    }

    public void testConcatenatedObjectsAreAllRead() {
        List<Object> values = Json.parseMany("{\"status\":\"200\"}{\"data\":[1]} , {\"x\":2}");
        eq(3, values.size());
    }

    public void testDuplicateKeysAreKeptNotLost() {
        Map<String, Object> m = Json.parseObject("{\"device_no\":\"A1\",\"device_no\":\"GATE\"}");
        eq("A1", m.get("device_no"));
        eq("GATE", m.get("device_no#2"));
    }

    public void testRejectsBadInputAndDeepNesting() {
        fails(IllegalArgumentException.class, () -> Json.parse("{\"a\":}"));
        fails(IllegalArgumentException.class, () -> Json.parse("{\"a\":1} x"));
        fails(IllegalArgumentException.class, () -> Json.parse("\"unterminated"));
        fails(IllegalArgumentException.class, () -> Json.parse("[".repeat(100) + "]".repeat(100)));
    }

    public void testLenientAccessors() {
        Map<String, Object> m = Json.parseObject("{\"id\":42,\"amt\":\"RM 18.50\",\"n\":\"3\",\"b\":\"true\"}");
        eq("42", Json.str(m, "id"));
        eq(new BigDecimal("18.50"), Json.dec(m, "amt"));
        eq(3, Json.integer(m, "n"));
        eq(Boolean.TRUE, Json.bool(m, "b"));
        eq(null, Json.dec(m, "missing"));
    }

    /** Regression: maps built in Java hold Integer/Long/Double, not BigDecimal. */
    public void testLenientAccessorsAcceptJavaNumbers() {
        Map<String, Object> m = Json.map("i", 29, "l", 7L, "d", 2.5, "nan", Double.NaN);
        eq(29, Json.integer(m, "i"));
        eq(new BigDecimal("7"), Json.dec(m, "l"));
        eq(new BigDecimal("2.5"), Json.dec(m, "d"));
        eq(null, Json.dec(m, "nan"));
        eq("29", Json.str(m, "i"));
    }

    public void testCanonicalWriterSortsKeys() {
        eq("{\"a\":1,\"b\":{\"c\":2,\"d\":3}}",
                Json.writeCanonical(Json.map("b", Json.map("d", 3, "c", 2), "a", 1)));
    }
}
