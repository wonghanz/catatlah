package catatlah;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns one sentence into a draft entry without any AI:
 * "lunch RM18 chicken rice", "grab 12.50 semalam", "allowance 800 income".
 * When something is unclear it asks a question instead of guessing.
 */
public class CaptureParser {

    /** Digits with optional thousands separators ("1,234.50") and an optional fractional part. */
    private static final String NUMBER = "(?:(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?|\\.\\d+)";
    private static final Pattern MONEY = Pattern.compile(
            "(?i)(?:\\b(rm|myr)\\s*(" + NUMBER + ")|(" + NUMBER + ")\\s*(rm|ringgit|myr|\u5757|\u5143|\u4ee4\u5409)?)");

    private static final String[] CATEGORY_NAMES = {"Food", "Transport", "Shopping", "Bills", "Study",
            "Entertainment", "Health"};
    private static final String[][] CATEGORY_WORDS = {
            {"lunch", "dinner", "breakfast", "brunch", "makan", "nasi", "mee", "roti", "kopi", "coffee", "teh", "tea",
                    "mamak", "hawker", "food", "meal", "snack", "boba", "\u5348\u9910", "\u665a\u9910", "\u65e9\u9910", "\u5496\u5561", "\u996d"},
            {"grab", "taxi", "lrt", "mrt", "bus", "petrol", "minyak", "toll", "tol", "parking", "tng", "train", "ktm",
                    "\u8f66\u8d39"},
            {"shopee", "lazada", "shopping", "clothes", "baju", "shoes", "kasut", "\u8d2d\u7269", "\u8863\u670d"},
            {"unifi", "tnb", "electric", "water", "bil", "bill", "phone", "postpaid", "prepaid", "internet", "rent",
                    "sewa", "\u623f\u79df", "\u7535\u8d39"},
            {"book", "buku", "tuition", "course", "printing", "fees", "yuran", "\u5b66\u8d39"},
            {"movie", "wayang", "netflix", "spotify", "game", "concert", "\u7535\u5f71"},
            {"clinic", "klinik", "pharmacy", "farmasi", "medicine", "ubat", "doctor"}};
    private static final String[] INCOME_WORDS = {"salary", "gaji", "income", "allowance", "elaun", "received",
            "refund", "\u5de5\u8d44", "\u6536\u5165", "\u96f6\u7528\u94b1"};
    private static final String[] FILLER = {"spent", "spend", "paid", "pay", "bought", "buy", "for", "on", "at", "the",
            "a", "an", "beli", "bayar", "untuk", "di", "today", "yesterday", "semalam", "kelmarin", "\u4eca\u5929", "\u6628\u5929",
            "\u82b1\u4e86", "\u4e70\u4e86", "rm", "myr", "ringgit", "income", "add", "log", "record", "catat", "last", "monday",
            "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"};

    private long amountSen = -1;
    private String description;
    private String category;
    private LocalDate date;
    private boolean income;
    private String question;

    /** The spending category for some words ("movie night" is Entertainment), or Other when none match. */
    public static String guessCategory(String text) {
        String lower = text == null ? "" : text.toLowerCase();
        for (int c = 0; c < CATEGORY_WORDS.length; c++) {
            for (String w : CATEGORY_WORDS[c]) {
                if (containsWord(lower, w)) {
                    return CATEGORY_NAMES[c];
                }
            }
        }
        return "Other";
    }

    public CaptureParser(String sentence, LocalDate today) {
        String text = Sanitizer.clean(sentence, 200);
        String lower = text.toLowerCase();

        Matcher m = MONEY.matcher(text);
        int start = -1;
        int end = -1;
        int candidates = 0;
        int markedCandidates = 0;
        boolean sure = false;
        int bestScore = 0;
        // a number marked with a currency unit wins; then one with sen (7.50); then the last plain number
        while (m.find()) {
            String number = m.group(2) != null ? m.group(2) : m.group(3);
            if (number == null) {
                continue;
            }
            boolean marked = m.group(1) != null || m.group(4) != null;
            candidates++;
            if (marked) {
                markedCandidates++;
            }
            int score = marked ? 3 : number.indexOf('.') >= 0 ? 2 : 1;
            if (score >= bestScore && !(sure && !marked)) {
                try {
                    long value = MoneyUtil.parse(number);
                    if (score > bestScore || !marked) {
                        amountSen = value;
                        start = m.start();
                        end = m.end();
                        bestScore = score;
                        sure = marked;
                    }
                } catch (InvalidInputException e) {
                    // too large or malformed: keep looking
                }
            }
        }
        if (amountSen <= 0) {
            amountSen = -1;
            question = candidates > 0 ? "That amount looks wrong. How much was it?" : "How much was it?";
        } else if (markedCandidates > 1) {
            question = "I saw more than one amount. Is " + MoneyUtil.format(amountSen) + " the total?";
        } else if (candidates > 1 && !sure) {
            question = "Is " + MoneyUtil.format(amountSen) + " the total?";
        }

        date = today;
        if (lower.contains("yesterday") || lower.contains("semalam") || lower.contains("\u6628\u5929")) {
            date = today.minusDays(1);
        } else if (lower.contains("kelmarin")) {
            date = today.minusDays(2);
        } else {
            for (DayOfWeek day : DayOfWeek.values()) {
                if (lower.contains("last " + day.name().toLowerCase())) {
                    LocalDate d = today.minusDays(1);
                    while (d.getDayOfWeek() != day) {
                        d = d.minusDays(1);
                    }
                    date = d;
                }
            }
        }

        for (String w : INCOME_WORDS) {
            if (lower.contains(w)) {
                income = true;
                break;
            }
        }
        category = income ? "Income" : guessCategory(lower);

        String rest = start >= 0 ? text.substring(0, start) + " " + text.substring(end) : text;
        StringBuilder desc = new StringBuilder();
        for (String word : rest.split("\\s+")) {
            String w = word.replaceAll("[,.!?;:]+$", "");
            if (w.isEmpty() || isFiller(w.toLowerCase())) {
                continue;
            }
            if (desc.length() > 0) {
                desc.append(' ');
            }
            desc.append(w);
        }
        if (desc.length() == 0) {
            description = income ? "Income" : category;
        } else {
            description = Character.toUpperCase(desc.charAt(0)) + desc.substring(1);
        }
        description = Sanitizer.clean(description, 60);
    }

    private static boolean isFiller(String w) {
        for (String f : FILLER) {
            if (f.equals(w)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsWord(String lower, String word) {
        if (word.charAt(0) > 0x2E80) {
            return lower.contains(word);
        }
        return Pattern.compile("(^|[^\\p{L}])" + Pattern.quote(word) + "($|[^\\p{L}])").matcher(lower).find();
    }

    public long getAmountSen() {
        return amountSen;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    public LocalDate getDate() {
        return date;
    }

    public boolean isIncome() {
        return income;
    }

    /** A question to ask the user, or null when the draft is clear. */
    public String getQuestion() {
        return question;
    }

    public boolean hasAmount() {
        return amountSen > 0;
    }
}
