package catatlah;

/**
 * Money helpers. All amounts are stored as whole sen (long), never as double,
 * so 0.10 + 0.20 is always exactly 0.30.
 */
public final class MoneyUtil {

    /** Largest amount accepted anywhere in the app: RM10,000,000.00 */
    public static final long MAX_SEN = 1_000_000_000L;

    private MoneyUtil() {
    }

    /**
     * Reads a nonnegative RM amount and rounds half up to the nearest sen.
     */
    public static long parse(String text) throws InvalidInputException {
        if (text == null) {
            throw new InvalidInputException("Please enter an amount.");
        }
        String s = text.trim();
        if (s.length() >= 2 && s.substring(0, 2).equalsIgnoreCase("rm")) {
            s = s.substring(2).trim();
        }
        s = s.replace(",", "");
        if (s.isEmpty()) {
            throw new InvalidInputException("Please enter an amount.");
        }
        int dot = s.indexOf('.');
        String whole = dot < 0 ? s : s.substring(0, dot);
        String fraction = dot < 0 ? "" : s.substring(dot + 1);
        if ((whole.isEmpty() && fraction.isEmpty()) || !allDigits(whole) || !allDigits(fraction)) {
            throw new InvalidInputException("\"" + text.trim() + "\" is not a valid amount. Example: 18.50");
        }
        if (whole.length() > 10) {
            throw new InvalidInputException("That amount is too large.");
        }
        long sen = whole.isEmpty() ? 0 : Long.parseLong(whole) * 100;
        if (!fraction.isEmpty()) sen += (fraction.charAt(0) - '0') * 10;
        if (fraction.length() >= 2) sen += fraction.charAt(1) - '0';
        if (fraction.length() >= 3 && fraction.charAt(2) >= '5') sen++;
        if (sen > MAX_SEN) {
            throw new InvalidInputException("Amounts above RM10,000,000.00 are not accepted.");
        }
        return sen;
    }

    /** Like parse, but zero is refused. */
    public static long parsePositive(String text) throws InvalidInputException {
        long sen = parse(text);
        if (sen <= 0) {
            throw new InvalidInputException("The amount must be more than zero.");
        }
        return sen;
    }

    private static boolean allDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** "RM 1,234.50", "-RM 3.00" */
    public static String format(long sen) {
        String sign = sen < 0 ? "-" : "";
        long abs = Math.abs(sen);
        String whole = Long.toString(abs / 100);
        StringBuilder grouped = new StringBuilder();
        int count = 0;
        for (int i = whole.length() - 1; i >= 0; i--) {
            grouped.insert(0, whole.charAt(i));
            count++;
            if (count % 3 == 0 && i > 0) {
                grouped.insert(0, ',');
            }
        }
        long cents = abs % 100;
        return sign + "RM " + grouped + "." + (cents < 10 ? "0" : "") + cents;
    }

    /** "1234.50", "-3.00" (no symbol, no grouping) */
    public static String plain(long sen) {
        String sign = sen < 0 ? "-" : "";
        long abs = Math.abs(sen);
        long cents = abs % 100;
        return sign + (abs / 100) + "." + (cents < 10 ? "0" : "") + cents;
    }
}
