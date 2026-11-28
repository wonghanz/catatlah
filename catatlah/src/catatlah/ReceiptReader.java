package catatlah;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the text of a Malaysian receipt (typed or pasted from a phone's text recognition) and checks it:
 * TOTAL / JUMLAH / GRAND TOTAL, SST, rounding to 5 sen, and the usual date formats.
 * Verdict: OCR_CONFIRMED, NEEDS_REVIEW or DUPLICATE_SUSPECT.
 */
public class ReceiptReader {

    // A decimal price, or a whole amount explicitly marked with a currency or total label.
    // Bare integers elsewhere may be receipt numbers, quantities or parts of a date.
    private static final String WHOLE = "(?:\\d{1,3}(?:,\\d{3})+|\\d+)";
    private static final Pattern AMOUNT = Pattern.compile(
            "(?i)(?:(?:\\b(?:rm|myr|total|jumlah)\\s*:?\\s*)(-?" + WHOLE + ")|"
                    + "(?<![\\d.,])(-?(?:" + WHOLE + ")?\\.\\d+))\\s*$");
    private static final Pattern GRAND = Pattern.compile(
            "(?i)\\b(grand\\s*total|net\\s*total|jumlah\\s*besar|amount\\s*due|total\\s*due|total\\s*payable)\\b");
    private static final Pattern TOTAL = Pattern.compile("(?i)\\b(total|jumlah)\\b");
    private static final Pattern NOT_TOTAL = Pattern.compile(
            "(?i)\\b(sub\\s*-?\\s*total|jumlah\\s*kecil|total\\s*(qty|quantity|items?|disc(ount)?|saving))\\b");
    private static final Pattern TAX = Pattern.compile("(?i)\\b(sst|service\\s*tax|sales\\s*tax|gst|cukai)\\b");
    private static final Pattern SERVICE = Pattern.compile(
            "(?i)\\b(service\\s*charge|svc\\s*charge|caj\\s*perkhidmatan)\\b");
    private static final Pattern ROUNDING = Pattern.compile("(?i)\\b(rounding|round\\s*adj|pelarasan)\\b");
    /** "SST (included)" / "termasuk SST": the tax is already inside the printed prices. */
    private static final Pattern INCLUSIVE = Pattern.compile("(?i)\\b(incl|included|inclusive|termasuk|nett)\\b");
    private static final Pattern SKIP = Pattern.compile("(?i)\\b(total|jumlah|sub\\s*total|sst|tax|cukai|gst|rounding|"
            + "cash|change|baki|tunai|card|visa|master|paid|tendered|service\\s*charge|discount|tel|invoice|receipt|resit)\\b");
    private static final Pattern DATE = Pattern.compile(
            "(\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}\\s+[A-Za-z]{3}\\s+\\d{4})");
    private static final DateTimeFormatter[] DATE_FORMATS = {
            f("dd/MM/uuuu"), f("d/M/uuuu"), f("dd-MM-uuuu"), f("d-M-uuuu"), f("dd/MM/uu"), f("dd-MM-uu"),
            f("uuuu-MM-dd"), DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH)};

    private String merchant;
    private LocalDate date;
    private long totalSen = -1;
    private long taxSen = 0;
    private long serviceChargeSen = 0;
    private long roundingSen = 0;
    private boolean taxIncluded = false;
    private String[] itemNames = new String[8];
    private long[] itemSens = new long[8];
    private int itemCount = 0;
    private String verdict;
    private String[] reasons = new String[6];
    private int reasonCount = 0;

    private static DateTimeFormatter f(String p) {
        return DateTimeFormatter.ofPattern(p).withResolverStyle(ResolverStyle.STRICT);
    }

    /** Parses the text. Call {@link #check} afterwards to get the verdict. */
    public ReceiptReader(String text) {
        String[] lines = text == null ? new String[0] : text.split("\\r?\\n");
        boolean grandFound = false;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            long amount = amountOn(line);
            boolean hasAmount = amount != Long.MIN_VALUE;
            // A date and the total often share one line ("Date: 15/11/2026 TOTAL RM 10.90"), so the date is
            // removed from the line and the rest of it is still read for a total.
            if (date == null) {
                Matcher dm = DATE.matcher(line);
                if (dm.find()) {
                    LocalDate d = parseDate(dm.group(1));
                    if (d != null) {
                        date = d;
                        line = (line.substring(0, dm.start()) + " " + line.substring(dm.end())).trim();
                        amount = amountOn(line);
                        hasAmount = amount != Long.MIN_VALUE;
                    }
                }
            }
            if (hasAmount && GRAND.matcher(line).find()) {
                totalSen = amount;
                grandFound = true;
            } else if (hasAmount && !grandFound && TOTAL.matcher(line).find() && !NOT_TOTAL.matcher(line).find()) {
                totalSen = amount;
            } else if (hasAmount && TAX.matcher(line).find()) {
                taxSen += amount;
                taxIncluded |= INCLUSIVE.matcher(line).find();
            } else if (hasAmount && SERVICE.matcher(line).find()) {
                serviceChargeSen += amount;
            } else if (hasAmount && ROUNDING.matcher(line).find()) {
                roundingSen += amount;
            } else if (hasAmount && totalSen < 0 && !SKIP.matcher(line).find()) {
                Matcher am = AMOUNT.matcher(line);
                String name = am.find() ? line.substring(0, am.start(am.group(1) == null ? 2 : 1)).trim() : "";
                if (name.toLowerCase().endsWith("rm")) {
                    name = name.substring(0, name.length() - 2).trim();
                }
                if (hasLetter(name)) {
                    addItem(name, amount);
                }
            } else if (merchant == null && !hasAmount && letterCount(line) >= 3
                    && !line.toLowerCase().matches(".*(tax invoice|receipt|resit|invois|tel[:.]|sst no|gst id).*")) {
                merchant = line;
            }
        }
    }

    /** The sen amount at the end of the line, or Long.MIN_VALUE when there is none. */
    private static long amountOn(String line) {
        Matcher am = AMOUNT.matcher(line);
        if (!am.find()) {
            return Long.MIN_VALUE;
        }
        String number = am.group(1) != null ? am.group(1) : am.group(2);
        boolean negative = number.startsWith("-");
        try {
            return MoneyUtil.parse(negative ? number.substring(1) : number) * (negative ? -1 : 1);
        } catch (InvalidInputException e) {
            return Long.MIN_VALUE;
        }
    }

    private void addItem(String name, long amount) {
        if (itemCount == itemNames.length) {
            String[] n2 = new String[itemNames.length * 2];
            long[] a2 = new long[itemSens.length * 2];
            for (int i = 0; i < itemCount; i++) {
                n2[i] = itemNames[i];
                a2[i] = itemSens[i];
            }
            itemNames = n2;
            itemSens = a2;
        }
        itemNames[itemCount] = name;
        itemSens[itemCount] = amount;
        itemCount++;
    }

    private static boolean hasLetter(String s) {
        return letterCount(s) > 0;
    }

    private static int letterCount(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (Character.isLetter(s.charAt(i))) {
                n++;
            }
        }
        return n;
    }

    static LocalDate parseDate(String text) {
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                return LocalDate.parse(text.trim(), format);
            } catch (DateTimeParseException ignored) {
                // try the next format
            }
        }
        return null;
    }

    private void reason(String r) {
        reasons[reasonCount++] = r;
    }

    /**
     * Decides whether the receipt can be trusted. A receipt is a likely duplicate when the user already has
     * an entry with the same amount and date and a description equal to the merchant name.
     */
    public String check(Ledger ledger, String username) {
        reasonCount = 0;
        if (ledger != null && merchant != null && date != null && totalSen > 0
                && ledger.looksDuplicate(username, totalSen, Sanitizer.clean(merchant, 60), date)) {
            verdict = "DUPLICATE_SUSPECT";
            reason("An entry with the same shop, date and amount is already in your ledger.");
            return verdict;
        }
        if (merchant == null) {
            reason("Could not read the shop name.");
        }
        if (date == null) {
            reason("Could not read the date.");
        }
        if (totalSen <= 0) {
            reason("Could not read a positive total.");
        }
        if (totalSen > 0 && itemCount > 0) {
            long items = 0;
            for (int i = 0; i < itemCount; i++) {
                items += itemSens[i];
            }
            long sum = items + serviceChargeSen + roundingSen + (taxIncluded ? 0 : taxSen);
            // A Malaysian receipt can be right in two ways: tax and service charge added on top of the
            // items, or a nett price list where the printed total already includes them.
            boolean nettItems = taxSen > 0 && items == totalSen;
            // cash totals are rounded to the nearest 5 sen, sometimes without a rounding line
            boolean cashRounding = roundingSen == 0 && totalSen % 5 == 0
                    && (Math.abs(sum - totalSen) <= 2 || Math.abs(sum + taxSen - totalSen) <= 2);
            if (sum != totalSen && !nettItems && !cashRounding) {
                reason("Items add up to " + MoneyUtil.format(sum) + " but the total says " + MoneyUtil.format(totalSen) + ".");
            }
        }
        verdict = reasonCount == 0 ? "OCR_CONFIRMED" : "NEEDS_REVIEW";
        if (reasonCount == 0) {
            reason("All fields are clear and the items add up.");
        }
        return verdict;
    }

    public String getMerchant() {
        return merchant;
    }

    public LocalDate getDate() {
        return date;
    }

    public long getTotalSen() {
        return totalSen;
    }

    public long getTaxSen() {
        return taxSen;
    }

    /** Service charge on top of the items (10% at many Malaysian restaurants), 0 when the receipt has none. */
    public long getServiceChargeSen() {
        return serviceChargeSen;
    }

    public int getItemCount() {
        return itemCount;
    }

    public String getItemName(int i) {
        return itemNames[i];
    }

    public long getItemSen(int i) {
        return itemSens[i];
    }

    public String getVerdict() {
        return verdict;
    }

    public String[] getReasons() {
        String[] out = new String[reasonCount];
        for (int i = 0; i < reasonCount; i++) {
            out[i] = reasons[i];
        }
        return out;
    }
}
