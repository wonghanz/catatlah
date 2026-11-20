package catatlah.core;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * An amount of money in integer minor units (sen). Never a floating-point value.
 * Parsing rejects anything that is not a plain decimal with at most two places,
 * because a silent zero is how a failed read turns into a wrong balance.
 */
public record Money(long sen, String currency) implements Comparable<Money> {

    private static final Pattern CODE = Pattern.compile("[A-Z]{3}");
    private static final Pattern PLAIN = Pattern.compile("-?\\d+(\\.\\d{1,2})?");

    public Money {
        Objects.requireNonNull(currency, "currency");
        if (!CODE.matcher(currency).matches()) {
            throw new IllegalArgumentException("Bad currency code: " + currency);
        }
    }

    public static Money of(long sen, String currency) {
        return new Money(sen, currency);
    }

    public static Money zero(String currency) {
        return new Money(0, currency);
    }

    public static Money myr(String text) {
        return parse(text, "MYR");
    }

    /** Parses "18", "18.5", "18.50", "RM 1,234.50", "-3.00". Throws on anything else. */
    public static Money parse(String text, String currency) {
        if (text == null) {
            throw new IllegalArgumentException("Amount is missing");
        }
        String cleaned = text.trim()
                .replaceFirst("(?i)^(rm|myr|usd|sgd|us\\$|s\\$|\\$)\\s*", "")
                .replace(",", "")
                .trim();
        if (!PLAIN.matcher(cleaned).matches()) {
            throw new IllegalArgumentException("Not a plain amount: " + text);
        }
        return fromDecimal(new BigDecimal(cleaned), currency);
    }

    /** Converts a decimal with at most two places. More places are rejected, not rounded. */
    public static Money fromDecimal(BigDecimal value, String currency) {
        Objects.requireNonNull(value, "value");
        BigDecimal scaled;
        try {
            scaled = value.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("More than two decimal places: " + value.toPlainString());
        }
        return new Money(scaled.movePointRight(2).longValueExact(), currency);
    }

    public BigDecimal toDecimal() {
        return BigDecimal.valueOf(sen, 2);
    }

    public Money plus(Money other) {
        requireSame(other);
        return new Money(Math.addExact(sen, other.sen), currency);
    }

    public Money minus(Money other) {
        requireSame(other);
        return new Money(Math.subtractExact(sen, other.sen), currency);
    }

    public Money times(long factor) {
        return new Money(Math.multiplyExact(sen, factor), currency);
    }

    /** Integer division in sen, rounded toward negative infinity. */
    public Money dividedBy(long divisor) {
        if (divisor == 0) {
            throw new ArithmeticException("Divide by zero");
        }
        return new Money(Math.floorDiv(sen, divisor), currency);
    }

    public Money abs() {
        return new Money(Math.abs(sen), currency);
    }

    public Money negate() {
        return new Money(-sen, currency);
    }

    public boolean isNegative() {
        return sen < 0;
    }

    public boolean isPositive() {
        return sen > 0;
    }

    public boolean isZero() {
        return sen == 0;
    }

    public boolean lessThan(Money other) {
        return compareTo(other) < 0;
    }

    public boolean greaterThan(Money other) {
        return compareTo(other) > 0;
    }

    /** "18.50" */
    public String plain() {
        return toDecimal().toPlainString();
    }

    /** "RM 1,234.50" for MYR, "USD 10.00" otherwise. */
    public String display() {
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ROOT));
        String number = format.format(toDecimal().abs());
        String sign = sen < 0 ? "-" : "";
        String prefix = "MYR".equals(currency) ? "RM " : currency + " ";
        return sign + prefix + number;
    }

    @Override
    public int compareTo(Money other) {
        requireSame(other);
        return Long.compare(sen, other.sen);
    }

    private void requireSame(Money other) {
        Objects.requireNonNull(other, "other");
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException("Currency mismatch: " + currency + " vs " + other.currency);
        }
    }

    @Override
    public String toString() {
        return display();
    }
}
