package catatlah.usage;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Daily AI allowance for the ledger, enforced on the server (the app's own limit can be bypassed by a modified
 * client). Same numbers as the app policy: ledger pool 20 a day; guest x1, Bronze x2, Silver x3, Gold x4;
 * the day resets in Asia/Kuala_Lumpur. One unit per user turn; refunds only for requests that were not served,
 * at most three a day.
 */
public final class AiUsage {

    public static final int LEDGER_BASE = 20;
    public static final int MAX_REFUNDS_PER_DAY = 3;
    public static final ZoneId RESET_ZONE = ZoneId.of("Asia/Kuala_Lumpur");

    private record Day(LocalDate date, int used, int refunds) {}

    private final Clock clock;
    private final Map<String, Day> days = new HashMap<>();

    public AiUsage(Clock clock) {
        this.clock = clock;
    }

    public static int multiplier(String level) {
        if (level == null) {
            return 1;
        }
        return switch (level.trim().toLowerCase(Locale.ROOT)) {
            case "bronze" -> 2;
            case "silver" -> 3;
            case "gold" -> 4;
            default -> 1;
        };
    }

    public static int limitFor(String level) {
        return LEDGER_BASE * multiplier(level);
    }

    private Day today(String userId) {
        LocalDate now = LocalDate.now(clock.withZone(RESET_ZONE));
        Day d = days.get(userId);
        if (d == null || !d.date().equals(now)) {
            d = new Day(now, 0, 0);
            days.put(userId, d);
        }
        return d;
    }

    /** Reserves one unit. Returns false when the allowance is used up. */
    public synchronized boolean reserve(String userId, String level) {
        Day d = today(userId);
        if (d.used() >= limitFor(level)) {
            return false;
        }
        days.put(userId, new Day(d.date(), d.used() + 1, d.refunds()));
        return true;
    }

    /** Gives a unit back when the request was not served. Capped per day. */
    public synchronized boolean refund(String userId) {
        Day d = today(userId);
        if (d.used() == 0 || d.refunds() >= MAX_REFUNDS_PER_DAY) {
            return false;
        }
        days.put(userId, new Day(d.date(), d.used() - 1, d.refunds() + 1));
        return true;
    }

    public synchronized int remaining(String userId, String level) {
        return Math.max(0, limitFor(level) - today(userId).used());
    }

    public synchronized int used(String userId) {
        return today(userId).used();
    }
}
