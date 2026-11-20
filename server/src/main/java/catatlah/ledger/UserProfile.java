package catatlah.ledger;

import catatlah.core.Money;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What the decision engine needs to know about one user beyond the ledger rows:
 * cash on hand, payday, budget, goal, recurring bills and BNPL instalments.
 */
public final class UserProfile {

    public record Bill(String name, Money amount, int dayOfMonth) {}

    public record Instalment(String provider, Money amount, LocalDate due, boolean paid, boolean late) {}

    public final String userId;
    public String currency = "MYR";
    public Money cashOnHand;          // nullable: user has not said
    public Integer paydayDay;         // 1..31, nullable
    public Money monthlyBudget;       // nullable
    public String goalTitle;
    public Money goalTarget;          // nullable
    public Money goalSaved;
    public LocalDate goalDeadline;
    public Money emergencySaved;
    public String level = "guest";
    public int age = 21;
    public final List<Bill> bills = new ArrayList<>();
    public final List<Instalment> instalments = new ArrayList<>();

    public UserProfile(String userId) {
        this.userId = Objects.requireNonNull(userId);
        this.goalSaved = Money.zero(currency);
        this.emergencySaved = Money.zero(currency);
    }

    /** Next payday strictly after today; 30 days ahead when the payday is unknown. */
    public LocalDate nextPayday(LocalDate today) {
        if (paydayDay == null) {
            return today.plusDays(30);
        }
        LocalDate candidate = onDay(today.withDayOfMonth(1), paydayDay);
        if (!candidate.isAfter(today)) {
            candidate = onDay(today.withDayOfMonth(1).plusMonths(1), paydayDay);
        }
        return candidate;
    }

    /** The payday that started the current cycle. */
    public LocalDate lastPayday(LocalDate today) {
        if (paydayDay == null) {
            return today.withDayOfMonth(1);
        }
        LocalDate next = nextPayday(today);
        return onDay(next.withDayOfMonth(1).minusMonths(1), paydayDay);
    }

    private static LocalDate onDay(LocalDate firstOfMonth, int day) {
        return firstOfMonth.withDayOfMonth(Math.min(day, firstOfMonth.lengthOfMonth()));
    }
}
