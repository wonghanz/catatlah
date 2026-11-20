package catatlah.ledger;

import catatlah.core.Json;
import catatlah.core.Money;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Parses the ledger-related replies of api2 into typed rows for our own database.
 * Rules taken from the response catalogue: HTTP 200 does not mean success, {@code status == "200"} does;
 * ids may be strings or numbers; amounts are strings; some replies are concatenated JSON objects.
 */
public final class Api2Replies {

    public record Status(boolean ok, String status, String message) {}

    public record LedgerRow(String name, String description, String balanceText, BigDecimal initialBalance) {}

    public record LedgerList(Status status, List<LedgerRow> ledgers, List<String> errors) {}

    public record TransactionList(Status status, List<Entry> entries, List<String> errors) {}

    private static final List<DateTimeFormatter> TDATE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT));

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("EEEE, MMMM d, uuuu h:mm:ss a", Locale.US);

    private Api2Replies() {}

    public static Status parseStatus(String body) {
        Map<String, Object> first = firstObject(body);
        return statusOf(first);
    }

    public static LedgerList parseLedgers(String body) {
        List<Map<String, Object>> objects = objects(body);
        Status status = statusOf(objects.isEmpty() ? Map.of() : objects.get(0));
        List<LedgerRow> rows = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (Map<String, Object> obj : objects) {
            List<Object> data = Json.arr(obj, "data");
            if (data == null) {
                continue;
            }
            for (Object item : data) {
                if (!(item instanceof Map<?, ?>)) {
                    errors.add("Ledger item is not an object");
                    continue;
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) item;
                String name = Json.str(m, "ledger_name");
                if (name == null || name.isBlank()) {
                    errors.add("Ledger without a name was skipped");
                    continue;
                }
                rows.add(new LedgerRow(name.trim(), Json.str(m, "description"), Json.str(m, "amount"),
                        Json.dec(m, "initial_balance")));
            }
        }
        return new LedgerList(status, rows, errors);
    }

    /**
     * @param ledgerName ledger these rows belong to; a name containing "income" marks rows as money in.
     */
    public static TransactionList parseTransactions(String body, String ledgerName, String userId) {
        List<Map<String, Object>> objects = objects(body);
        Status status = statusOf(objects.isEmpty() ? Map.of() : objects.get(0));
        List<Entry> entries = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Entry.Direction direction = ledgerName.toLowerCase(Locale.ROOT).contains("income")
                ? Entry.Direction.IN : Entry.Direction.OUT;
        int index = 0;
        for (Map<String, Object> obj : objects) {
            List<Object> data = Json.arr(obj, "data");
            if (data == null) {
                continue;
            }
            for (Object item : data) {
                index++;
                if (!(item instanceof Map<?, ?>)) {
                    errors.add("Row " + index + " is not an object");
                    continue;
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) item;
                try {
                    entries.add(toEntry(m, ledgerName, userId, direction, index));
                } catch (IllegalArgumentException e) {
                    errors.add("Row " + index + ": " + e.getMessage());
                }
            }
        }
        return new TransactionList(status, entries, errors);
    }

    private static Entry toEntry(Map<String, Object> m, String ledgerName, String userId,
                                 Entry.Direction direction, int index) {
        String raw = Json.str(m, "description");
        TagCodec.Tagged tagged = TagCodec.decode(raw);
        String currency = tagged.currency() == null ? "MYR" : tagged.currency();

        BigDecimal amountValue = Json.dec(m, "amount");
        if (amountValue == null) {
            throw new IllegalArgumentException("amount is missing or not a number");
        }
        Money amount = Money.fromDecimal(amountValue.abs(), currency);

        LocalDate date = parseDate(Json.str(m, "tdate"), Json.str(m, "time"));
        String details = Json.str(m, "details");
        boolean opening = details != null && details.trim().equalsIgnoreCase("Balance b/f");

        String id = Json.str(m, "id");
        String tranNo = Json.str(m, "tran_no");
        String category = tagged.category() != null ? tagged.category() : Json.str(m, "category");
        String entryId = id != null ? "api2:" + ledgerName + ":" + id : "api2:" + ledgerName + ":row" + index;

        return new Entry(entryId, userId, ledgerName, tranNo, amount, direction, category, tagged.text(),
                raw, date, "api2", opening);
    }

    static LocalDate parseDate(String tdate, String time) {
        if (tdate != null && !tdate.isBlank()) {
            for (DateTimeFormatter f : TDATE_FORMATS) {
                try {
                    return LocalDate.parse(tdate.trim(), f);
                } catch (DateTimeParseException ignored) {
                    // try the next format
                }
            }
        }
        if (time != null && !time.isBlank()) {
            try {
                return java.time.LocalDateTime.parse(time.trim(), TIME_FORMAT).toLocalDate();
            } catch (DateTimeParseException ignored) {
                // fall through
            }
        }
        throw new IllegalArgumentException("date is missing or unreadable");
    }

    private static Status statusOf(Map<String, Object> obj) {
        String status = Json.str(obj, "status");
        String message = Json.str(obj, "message");
        boolean ok = status != null && status.trim().equals("200");
        return new Status(ok, status, message);
    }

    private static Map<String, Object> firstObject(String body) {
        List<Map<String, Object>> objects = objects(body);
        return objects.isEmpty() ? Map.of() : objects.get(0);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(String body) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (body == null || body.isBlank()) {
            return result;
        }
        for (Object value : Json.parseMany(body)) {
            if (value instanceof Map<?, ?> map) {
                result.add((Map<String, Object>) map);
            } else if (value instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> map) {
                        result.add((Map<String, Object>) map);
                    }
                }
            }
        }
        return result;
    }
}
