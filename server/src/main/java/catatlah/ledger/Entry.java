package catatlah.ledger;

import catatlah.core.Json;
import catatlah.core.Money;

import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;

/**
 * One confirmed ledger row. The amount is always positive; direction says whether money went out or came in.
 */
public record Entry(
        String id,
        String userId,
        String ledger,
        String tranNo,
        Money amount,
        Direction direction,
        String category,
        String description,
        String rawDescription,
        LocalDate date,
        String source,
        boolean balanceBroughtForward) {

    public enum Direction { OUT, IN }

    public Entry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(ledger, "ledger");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(date, "date");
        if (amount.isNegative()) {
            throw new IllegalArgumentException("Entry amount must not be negative");
        }
        if (description == null || description.isBlank()) {
            description = "Entry";
        }
        if (source == null) {
            source = "manual";
        }
    }

    /** True when this row counts as spending (opening balances never do). */
    public boolean isSpending() {
        return direction == Direction.OUT && !balanceBroughtForward;
    }

    public Entry withAmountAndDescription(Money newAmount, String newDescription, String newCategory) {
        return new Entry(id, userId, ledger, tranNo, newAmount, direction,
                newCategory == null ? category : newCategory,
                newDescription == null ? description : newDescription,
                TagCodec.encode(newAmount.currency(), newCategory == null ? category : newCategory,
                        newDescription == null ? description : newDescription),
                date, source, balanceBroughtForward);
    }

    public Map<String, Object> toMap() {
        return Json.map(
                "id", id,
                "ledger", ledger,
                "tranNo", tranNo,
                "amount", amount.plain(),
                "amountDisplay", amount.display(),
                "currency", amount.currency(),
                "direction", direction.name(),
                "category", category,
                "description", description,
                "rawDescription", rawDescription,
                "date", date.toString(),
                "source", source,
                "balanceBroughtForward", balanceBroughtForward);
    }

    public static Entry fromMap(String userId, Map<String, Object> m) {
        String currency = Json.str(m, "currency");
        return new Entry(
                Json.str(m, "id"),
                userId,
                Json.str(m, "ledger"),
                Json.str(m, "tranNo"),
                Money.parse(Json.str(m, "amount"), currency == null ? "MYR" : currency),
                Direction.valueOf(Json.str(m, "direction")),
                Json.str(m, "category"),
                Json.str(m, "description"),
                Json.str(m, "rawDescription"),
                LocalDate.parse(Json.str(m, "date")),
                Json.str(m, "source"),
                Boolean.TRUE.equals(Json.bool(m, "balanceBroughtForward")));
    }
}
