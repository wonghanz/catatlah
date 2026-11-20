package catatlah.agent;

import catatlah.core.Money;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns one sentence into a draft entry without any model (feature L1's fallback).
 * English, Bahasa Malaysia and simple Chinese phrasing: "lunch RM18 chicken rice",
 * "grab 12.50 semalam", "午餐 18", "salary 3500 income".
 */
public final class CaptureParser {

    public record Draft(Money amount, String description, String category, LocalDate date, boolean income,
                        Map<String, Double> confidence, String question) {
        public boolean complete() {
            return amount != null && question == null;
        }
    }

    private static final Pattern MONEY = Pattern.compile(
            "(?i)(?:\\b(rm|myr)\\s*(\\d+(?:[.,]\\d{1,2})?)|(\\d+(?:\\.\\d{1,2})?)\\s*(rm|ringgit|myr|块|元|令吉)?)");
    private static final Map<String, List<String>> CATEGORIES = new LinkedHashMap<>();

    static {
        CATEGORIES.put("Food", List.of("lunch", "dinner", "breakfast", "brunch", "makan", "nasi", "mee", "roti",
                "kopi", "coffee", "teh", "tea", "mamak", "hawker", "food", "meal", "snack", "bubble tea", "boba",
                "午餐", "晚餐", "早餐", "咖啡", "吃", "饭"));
        CATEGORIES.put("Transport", List.of("grab", "taxi", "lrt", "mrt", "bus", "petrol", "minyak", "toll", "tol",
                "parking", "touch n go", "tng", "train", "ktm", "车费", "油"));
        CATEGORIES.put("Shopping", List.of("shopee", "lazada", "shopping", "clothes", "baju", "shoes", "kasut",
                "购物", "衣服"));
        CATEGORIES.put("Bills", List.of("unifi", "tnb", "electric", "water", "bil", "bill", "phone", "postpaid",
                "prepaid", "internet", "rent", "sewa", "房租", "电费"));
        CATEGORIES.put("Study", List.of("book", "buku", "tuition", "course", "printing", "fees", "yuran", "学费"));
        CATEGORIES.put("Entertainment", List.of("movie", "wayang", "netflix", "spotify", "game", "concert", "电影"));
        CATEGORIES.put("Health", List.of("clinic", "klinik", "pharmacy", "farmasi", "medicine", "ubat", "doctor"));
    }

    private static final List<String> INCOME_WORDS = List.of("salary", "gaji", "income", "allowance", "elaun",
            "received", "dapat", "refund", "工资", "收入", "零用钱");
    private static final List<String> FILLER = List.of("spent", "spend", "paid", "pay", "bought", "buy", "for",
            "on", "at", "the", "a", "an", "beli", "bayar", "untuk", "di", "today", "hari ini", "yesterday",
            "semalam", "kelmarin", "今天", "昨天", "花了", "买了", "rm", "myr", "ringgit", "income", "ledger",
            "add", "log", "record", "catat");

    private CaptureParser() {}

    public static Draft parse(String sentence, LocalDate today) {
        String text = Guard.cleanText(sentence, 200);
        String lower = text.toLowerCase(Locale.ROOT);
        Map<String, Double> confidence = new LinkedHashMap<>();

        Money amount = null;
        Matcher m = MONEY.matcher(text);
        int amountStart = -1;
        int amountEnd = -1;
        int candidates = 0;
        while (m.find()) {
            String number = m.group(2) != null ? m.group(2) : m.group(3);
            if (number == null) {
                continue;
            }
            boolean marked = m.group(1) != null || m.group(4) != null;
            candidates++;
            if (amount == null || marked) {
                try {
                    amount = Money.parse(number.replace(',', '.'), "MYR");
                    amountStart = m.start();
                    amountEnd = m.end();
                    confidence.put("amount", marked ? 0.97 : 0.8);
                    if (marked) {
                        break;
                    }
                } catch (IllegalArgumentException ignored) {
                    // try the next number
                }
            }
        }
        String question = null;
        if (amount == null) {
            question = "How much was it?";
        } else if (!Guard.isValidAmount(amount)) {
            question = "That amount looks wrong. How much was it?";
            amount = null;
        } else if (candidates > 1 && confidence.get("amount") < 0.9) {
            question = "Is " + amount.display() + " the total?";
        }

        LocalDate date = today;
        if (lower.contains("yesterday") || lower.contains("semalam") || lower.contains("昨天")) {
            date = today.minusDays(1);
        } else if (lower.contains("kelmarin")) {
            date = today.minusDays(2);
        } else {
            for (DayOfWeek day : DayOfWeek.values()) {
                String name = "last " + day.name().toLowerCase(Locale.ROOT);
                if (lower.contains(name)) {
                    LocalDate d = today.minusDays(1);
                    while (d.getDayOfWeek() != day) {
                        d = d.minusDays(1);
                    }
                    date = d;
                }
            }
        }
        confidence.put("date", date.equals(today) ? 0.9 : 0.95);

        boolean income = INCOME_WORDS.stream().anyMatch(lower::contains);

        String category = income ? "Income" : null;
        if (!income) {
            for (Map.Entry<String, List<String>> e : CATEGORIES.entrySet()) {
                for (String word : e.getValue()) {
                    if (containsWord(lower, word)) {
                        category = e.getKey();
                        break;
                    }
                }
                if (category != null) {
                    break;
                }
            }
        }
        confidence.put("category", category == null ? 0.4 : 0.85);
        if (category == null) {
            category = "Other";
        }

        String rest = amountStart >= 0 ? (text.substring(0, amountStart) + " " + text.substring(amountEnd)) : text;
        StringBuilder desc = new StringBuilder();
        for (String word : rest.split("\\s+")) {
            String w = word.replaceAll("[,.!?;:]+$", "");
            if (w.isEmpty() || FILLER.contains(w.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (desc.length() > 0) {
                desc.append(' ');
            }
            desc.append(w);
        }
        String description = desc.length() == 0 ? (income ? "Income" : category) : capitalise(desc.toString());
        description = Guard.cleanText(description, Guard.MAX_DESCRIPTION);
        confidence.put("description", desc.length() == 0 ? 0.5 : 0.85);

        return new Draft(amount, description, category, date, income, confidence, question);
    }

    private static boolean containsWord(String lower, String word) {
        if (word.chars().anyMatch(c -> c > 0x2E80)) {
            return lower.contains(word);
        }
        return Pattern.compile("(^|[^\\p{L}])" + Pattern.quote(word) + "($|[^\\p{L}])").matcher(lower).find();
    }

    private static String capitalise(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }
}
