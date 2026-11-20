package catatlah.receipts;

import catatlah.core.Money;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads recognised receipt text (from on-device OCR) into fields, then decides whether the
 * result can be trusted. Rules are written for Malaysian receipts: TOTAL / JUMLAH / GRAND TOTAL,
 * SST lines, cash rounding to 5 sen, and the usual date formats.
 */
public final class ReceiptScanner {

    public enum Verdict { OCR_CONFIRMED, NEEDS_REVIEW, DUPLICATE_SUSPECT }

    public record Item(String name, Money price) {}

    public record Parsed(String merchant, LocalDate date, Money total, Money tax, Money rounding,
                         List<Item> items, Map<String, Double> confidence) {}

    public record Decision(Verdict verdict, List<String> reasons) {}

    /** Something already in the ledger, used for the duplicate check. */
    public record Known(String merchant, LocalDate date, Money amount) {}

    private static final Pattern AMOUNT = Pattern.compile("(-?\\d{1,3}(?:,\\d{3})*(?:\\.\\d{2})|-?\\d+\\.\\d{2})\\s*$");
    private static final Pattern GRAND = Pattern.compile(
            "(?i)\\b(grand\\s*total|net\\s*total|jumlah\\s*besar|amount\\s*due|total\\s*due|total\\s*payable)\\b");
    private static final Pattern TOTAL = Pattern.compile("(?i)\\b(total|jumlah)\\b");
    private static final Pattern NOT_TOTAL = Pattern.compile(
            "(?i)\\b(sub\\s*-?\\s*total|total\\s*(qty|quantity|items?|disc(ount)?|saving)|jumlah\\s*(kuantiti|item))\\b");
    private static final Pattern TAX = Pattern.compile("(?i)\\b(sst|service\\s*tax|sales\\s*tax|gst|cukai)\\b");
    private static final Pattern ROUNDING = Pattern.compile("(?i)\\b(rounding|round\\s*adj|pelarasan)\\b");
    private static final Pattern SKIP_ITEM = Pattern.compile(
            "(?i)\\b(total|jumlah|sub\\s*total|sst|tax|cukai|gst|rounding|cash|change|baki|tunai|card|visa|"
                    + "master|paid|tendered|service\\s*charge|discount|tel|invoice|receipt|resit)\\b");
    private static final Pattern DATE = Pattern.compile(
            "(\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}\\s+[A-Za-z]{3}\\s+\\d{4})");
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            f("dd/MM/uuuu"), f("d/M/uuuu"), f("dd-MM-uuuu"), f("d-M-uuuu"), f("dd/MM/uu"), f("dd-MM-uu"),
            f("uuuu-MM-dd"), DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH));

    private static DateTimeFormatter f(String pattern) {
        return DateTimeFormatter.ofPattern(pattern).withResolverStyle(ResolverStyle.STRICT);
    }

    private ReceiptScanner() {}

    /**
     * @param lineConfidence optional OCR confidence per line index (0..1); missing lines count as 0.95.
     */
    public static Parsed parse(String text, Map<Integer, Double> lineConfidence) {
        String[] lines = text == null ? new String[0] : text.split("\\r?\\n");
        String merchant = null;
        LocalDate date = null;
        Money total = null;
        boolean totalFromGrand = false;
        Money tax = null;
        Money rounding = null;
        List<Item> items = new ArrayList<>();
        Map<String, Double> conf = new LinkedHashMap<>();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            double c = lineConfidence == null ? 0.95 : lineConfidence.getOrDefault(i, 0.95);
            Money amount = trailingAmount(line);

            if (date == null) {
                Matcher dm = DATE.matcher(line);
                if (dm.find()) {
                    LocalDate parsed = parseDate(dm.group(1));
                    if (parsed != null) {
                        date = parsed;
                        conf.put("date", c);
                        continue;
                    }
                }
            }

            if (amount != null && GRAND.matcher(line).find()) {
                total = amount;
                totalFromGrand = true;
                conf.put("total", c);
                continue;
            }
            if (amount != null && !totalFromGrand && TOTAL.matcher(line).find() && !NOT_TOTAL.matcher(line).find()
                    && !TAX.matcher(line).find()) {
                total = amount;
                conf.put("total", c);
                continue;
            }
            if (amount != null && TAX.matcher(line).find()) {
                tax = amount;
                conf.put("tax", c);
                continue;
            }
            if (amount != null && ROUNDING.matcher(line).find()) {
                rounding = amount;
                continue;
            }
            if (amount != null && total == null && !SKIP_ITEM.matcher(line).find()) {
                String name = line.substring(0, line.length() - amountText(line).length()).trim()
                        .replaceAll("(?i)\\s*(rm|myr)\\s*$", "").trim();
                if (!name.isEmpty() && name.chars().anyMatch(Character::isLetter)) {
                    items.add(new Item(name, amount));
                    conf.merge("items", c, Math::min);
                }
                continue;
            }
            if (merchant == null && amount == null && line.chars().filter(Character::isLetter).count() >= 3
                    && !line.matches("(?i).*(tax\\s*invoice|receipt|resit|invois|tel[:.]|gst\\s*id|sst\\s*no).*")) {
                merchant = line;
                conf.put("merchant", c);
            }
        }
        if (total != null && !conf.containsKey("total")) {
            conf.put("total", 0.6);
        }
        return new Parsed(merchant, date, total, tax, rounding, items, conf);
    }

    public static Decision decide(Parsed p, List<Known> recent, boolean sameImageSeenBefore) {
        List<String> reasons = new ArrayList<>();
        if (sameImageSeenBefore) {
            return new Decision(Verdict.DUPLICATE_SUSPECT, List.of("This receipt image was scanned before."));
        }
        if (p.total() != null && p.date() != null && recent != null) {
            for (Known k : recent) {
                boolean sameMerchant = p.merchant() != null && k.merchant() != null
                        && p.merchant().equalsIgnoreCase(k.merchant());
                if (sameMerchant && p.date().equals(k.date()) && p.total().equals(k.amount())) {
                    return new Decision(Verdict.DUPLICATE_SUSPECT,
                            List.of("An entry with the same merchant, date and amount already exists."));
                }
            }
        }
        for (String field : List.of("merchant", "date", "total")) {
            Double c = p.confidence().get(field);
            if (c == null) {
                reasons.add("Could not read the " + field + ".");
            } else if (c < 0.90) {
                reasons.add("The " + field + " is unclear.");
            }
        }
        if (p.total() != null && !p.items().isEmpty()) {
            long sum = 0;
            for (Item item : p.items()) {
                sum += item.price().sen();
            }
            if (p.tax() != null) {
                sum += p.tax().sen();
            }
            if (p.rounding() != null) {
                sum += p.rounding().sen();
            }
            if (sum != p.total().sen()) {
                reasons.add("Items add up to " + Money.of(sum, p.total().currency()).display()
                        + " but the total says " + p.total().display() + ".");
            }
            Double itemConf = p.confidence().get("items");
            if (itemConf != null && itemConf < 0.90) {
                reasons.add("Some item lines are unclear.");
            }
        }
        if (p.total() != null && !p.total().isPositive()) {
            reasons.add("The total is not a positive amount.");
        }
        return reasons.isEmpty()
                ? new Decision(Verdict.OCR_CONFIRMED, List.of("All fields are clear and the items add up."))
                : new Decision(Verdict.NEEDS_REVIEW, reasons);
    }

    private static Money trailingAmount(String line) {
        String text = amountText(line);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Money.parse(text, "MYR");
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String amountText(String line) {
        Matcher m = AMOUNT.matcher(line);
        return m.find() ? m.group(1) : "";
    }

    static LocalDate parseDate(String text) {
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                LocalDate d = LocalDate.parse(text.trim(), format);
                if (d.getYear() < 100) {
                    d = d.plusYears(2000);
                }
                return d;
            } catch (DateTimeParseException ignored) {
                // next
            }
        }
        return null;
    }
}
