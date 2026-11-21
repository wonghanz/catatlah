package catatlah;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * One API call: the method, the path, query values and the flat JSON body, with checked getters that
 * turn bad input into a 400 reply with a clear message.
 */
public final class ApiRequest {

    private final String method;
    private final String path;
    private final String[] queryKeys;
    private final String[] queryValues;
    private final String[] bodyKeys;
    private final String[] bodyValues;
    private final boolean fromLoopback;
    private final String remote;
    private User user;

    public ApiRequest(String method, String path, String rawQuery, String body, boolean fromLoopback)
            throws ApiException {
        this(method, path, rawQuery, body, fromLoopback, "");
    }

    public ApiRequest(String method, String path, String rawQuery, String body, boolean fromLoopback, String remote)
            throws ApiException {
        this.method = method;
        this.path = path;
        this.fromLoopback = fromLoopback;
        this.remote = remote == null ? "" : remote;
        String[][] q = parseQuery(rawQuery);
        queryKeys = q[0];
        queryValues = q[1];
        if (body == null || body.isBlank()) {
            bodyKeys = new String[0];
            bodyValues = new String[0];
        } else {
            String[][] b = JsonText.parseFlat(body);
            if (b == null) {
                throw new ApiException(400, "The request body must be a flat JSON object.");
            }
            bodyKeys = b[0];
            bodyValues = b[1];
        }
    }

    private static String[][] parseQuery(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new String[][]{new String[0], new String[0]};
        }
        String[] parts = raw.split("&");
        String[] keys = new String[parts.length];
        String[] values = new String[parts.length];
        for (int i = 0; i < parts.length; i++) {
            int eq = parts[i].indexOf('=');
            String k = eq < 0 ? parts[i] : parts[i].substring(0, eq);
            String v = eq < 0 ? "" : parts[i].substring(eq + 1);
            try {
                keys[i] = URLDecoder.decode(k, StandardCharsets.UTF_8);
                values[i] = URLDecoder.decode(v, StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                keys[i] = "";
                values[i] = "";
            }
        }
        return new String[][]{keys, values};
    }

    public String getMethod() {
        return method;
    }

    public String getPath() {
        return path;
    }

    public boolean isFromLoopback() {
        return fromLoopback;
    }

    public User getUser() {
        return user;
    }

    void setUser(User user) {
        this.user = user;
    }

    public String query(String key) {
        for (int i = 0; i < queryKeys.length; i++) {
            if (queryKeys[i].equals(key)) {
                return queryValues[i];
            }
        }
        return "";
    }

    /** True when the body has this field (even if empty). */
    public boolean has(String key) {
        for (String k : bodyKeys) {
            if (k.equals(key)) {
                return true;
            }
        }
        return false;
    }

    /** A body value as text ("" when missing). */
    public String raw(String key) {
        for (int i = 0; i < bodyKeys.length; i++) {
            if (bodyKeys[i].equals(key)) {
                return bodyValues[i];
            }
        }
        return "";
    }

    /** Cleaned text, possibly empty. */
    public String text(String key, int maxLength) {
        return Sanitizer.clean(raw(key), maxLength);
    }

    public String required(String key, int maxLength, String label) throws ApiException {
        String s = text(key, maxLength);
        if (s.isEmpty()) {
            throw new ApiException(400, label + " cannot be empty.");
        }
        return s;
    }

    public long money(String key) throws ApiException {
        try {
            return MoneyUtil.parsePositive(raw(key));
        } catch (InvalidInputException e) {
            throw new ApiException(400, e.getMessage());
        }
    }

    /** Money where zero is allowed; returns fallback when the field is missing. */
    public long moneyOrZero(String key, long fallback) throws ApiException {
        String s = raw(key).trim();
        if (s.isEmpty()) {
            return fallback;
        }
        try {
            return MoneyUtil.parse(s);
        } catch (InvalidInputException e) {
            throw new ApiException(400, e.getMessage());
        }
    }

    public int integer(String key, int min, int max, String label) throws ApiException {
        try {
            int n = Integer.parseInt(raw(key).trim());
            if (n >= min && n <= max) {
                return n;
            }
        } catch (NumberFormatException ignored) {
            // fall through
        }
        throw new ApiException(400, label + " must be a whole number from " + min + " to " + max + ".");
    }

    /** A date within five years of today; the fallback when the field is empty. */
    public LocalDate date(String key, LocalDate fallback, LocalDate today) throws ApiException {
        String s = raw(key).trim();
        if (s.isEmpty()) {
            if (fallback == null) {
                throw new ApiException(400, "Please give a date.");
            }
            return fallback;
        }
        LocalDate d = ConsoleUI.parseDate(s);
        if (d == null || d.isBefore(today.minusYears(5)) || d.isAfter(today.plusYears(5))) {
            throw new ApiException(400, "Use a date like 2026-11-20.");
        }
        return d;
    }

    public boolean flag(String key) {
        String s = raw(key).trim().toLowerCase();
        return s.equals("true") || s.equals("yes") || s.equals("1");
    }

    public char[] password(String key) {
        return raw(key).toCharArray();
    }

    /** The caller's IP address, used only for rate limiting (never stored or shown). */
    public String getRemote() {
        return remote;
    }
}
