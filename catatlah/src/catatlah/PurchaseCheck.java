package catatlah;

/**
 * The result of "Can I afford this?". The verdict is decided here, in Java, from the user's own numbers.
 * The AI may explain it in words, but never chooses it.
 *
 * A = cash on hand (or income since payday minus spending since payday)
 * O = instalments due before the next payday
 * C = cost, P = days to payday, r = daily savings the goal needs (at least RM1)
 * margin M = A - O - C,  daily room S = M / P,  goal delay d = C / r (rounded up)
 */
public class PurchaseCheck {

    public static final String INSUFFICIENT_DATA = "INSUFFICIENT_DATA";
    public static final String OVER_BUDGET = "OVER_BUDGET";
    public static final String DEFER_TO_PAYDAY = "DEFER_TO_PAYDAY";
    public static final String DELAYS_GOAL = "DELAYS_GOAL";
    public static final String CAUTION = "CAUTION";
    public static final String SAFE = "SAFE";

    /** Configurable starting points, not research results. */
    public static final long MIN_DAILY_ROOM_SEN = 1000;     // RM10 a day
    public static final int GOAL_DELAY_DAYS = 14;
    public static final int DEFER_WINDOW_DAYS = 7;
    public static final int CAUTION_PERCENT_OF_INCOME = 15;
    public static final int BNPL_PERCENT_OF_INCOME = 20;

    private final String item;
    private final long costSen;
    private final boolean availableKnown;
    private final long availableSen;
    private final long obligationsSen;
    private final int daysToPayday;
    private final long requiredDailySen;     // 0 = no goal
    private final long cycleIncomeSen;       // 0 = unknown
    private final long bnplNext30Sen;

    private String verdict;
    private String[] reasons = new String[6];
    private int reasonCount = 0;
    private long marginSen;
    private long dailyRoomSen;
    private long goalDelayDays = -1;

    public PurchaseCheck(String item, long costSen, boolean availableKnown, long availableSen, long obligationsSen,
                         int daysToPayday, long requiredDailySen, long cycleIncomeSen, long bnplNext30Sen) {
        if (costSen <= 0) {
            throw new IllegalArgumentException("Cost must be more than zero");
        }
        this.item = item == null || item.isBlank() ? "this" : item;
        this.costSen = costSen;
        this.availableKnown = availableKnown;
        this.availableSen = availableSen;
        this.obligationsSen = Math.max(0, obligationsSen);
        this.daysToPayday = Math.max(0, daysToPayday);
        this.requiredDailySen = Math.max(0, requiredDailySen);
        this.cycleIncomeSen = Math.max(0, cycleIncomeSen);
        this.bnplNext30Sen = Math.max(0, bnplNext30Sen);
        decide();
    }

    private static int rank(String v) {
        if (v.equals(INSUFFICIENT_DATA)) {
            return 5;
        }
        if (v.equals(OVER_BUDGET)) {
            return 4;
        }
        if (v.equals(DEFER_TO_PAYDAY)) {
            return 3;
        }
        if (v.equals(DELAYS_GOAL)) {
            return 2;
        }
        if (v.equals(CAUTION)) {
            return 1;
        }
        return 0;
    }

    /** The CAUTION sentence, built from whichever numbers actually fired (there can be two causes). */
    private final StringBuilder cautionReason = new StringBuilder();

    private void found(String v, String reason) {
        if (verdict == null || rank(v) > rank(verdict)) {
            verdict = v;
        }
        reasons[reasonCount++] = reason;
    }

    private void decide() {
        int p = Math.max(daysToPayday, 1);
        if (requiredDailySen > 0) {
            long r = Math.max(100, requiredDailySen);
            goalDelayDays = (costSen + r - 1) / r;
        }
        if (!availableKnown) {
            found(INSUFFICIENT_DATA, "I need your cash on hand or your income since payday to check this.");
            return;
        }
        marginSen = availableSen - obligationsSen - costSen;
        dailyRoomSen = Math.floorDiv(marginSen, p);

        if (marginSen < 0) {
            found(OVER_BUDGET, "This puts you " + MoneyUtil.format(-marginSen) + " short before payday.");
        } else {
            if (dailyRoomSen < MIN_DAILY_ROOM_SEN && daysToPayday <= DEFER_WINDOW_DAYS) {
                found(DEFER_TO_PAYDAY, "Payday is in " + daysToPayday + " days; buying now leaves "
                        + MoneyUtil.format(dailyRoomSen) + " a day.");
            }
            boolean thinBuffer = cycleIncomeSen > 0 && marginSen * 100 < cycleIncomeSen * CAUTION_PERCENT_OF_INCOME;
            boolean thinDaily = dailyRoomSen * 10 < MIN_DAILY_ROOM_SEN * 15;
            if (thinBuffer || thinDaily) {
                found(CAUTION, "Affordable, but it leaves " + MoneyUtil.format(marginSen) + " spare before payday.");
                cautionReason.append("Affordable, but it leaves ").append(MoneyUtil.format(marginSen))
                        .append(" spare before payday.");
            }
        }
        if (goalDelayDays >= GOAL_DELAY_DAYS) {
            found(DELAYS_GOAL, "This pushes your goal back about " + goalDelayDays + " days.");
        }
        if (cycleIncomeSen > 0 && bnplNext30Sen * 100 > cycleIncomeSen * BNPL_PERCENT_OF_INCOME) {
            String now = "Instalments due in the next 30 days are " + MoneyUtil.format(bnplNext30Sen)
                    + ", a large share of your income.";
            found(CAUTION, now);
            if (cautionReason.length() > 0) {
                cautionReason.append(' ');
            }
            cautionReason.append(now);
        }
        if (verdict == null) {
            verdict = SAFE;
        }
    }

    /** Plain explanation built only from the computed numbers (used when the AI is off or unreliable). */
    public String explain() {
        if (verdict.equals(INSUFFICIENT_DATA)) {
            return "I need your cash on hand or your income since payday to check this. Set it in 'My numbers'.";
        }
        if (verdict.equals(OVER_BUDGET)) {
            return "Not yet: buying " + item + " puts you " + MoneyUtil.format(-marginSen) + " short before payday.";
        }
        if (verdict.equals(DEFER_TO_PAYDAY)) {
            return "Wait for payday in " + daysToPayday + " days; buying now leaves " + MoneyUtil.format(dailyRoomSen)
                    + " a day.";
        }
        if (verdict.equals(DELAYS_GOAL)) {
            return "You can afford " + item + ", but it pushes your goal back about " + goalDelayDays + " days.";
        }
        if (verdict.equals(CAUTION)) {
            // Never explain a CAUTION caused by instalments with a sentence about spare money: say what fired.
            return cautionReason.length() > 0 ? cautionReason.toString()
                    : "Affordable, but it leaves " + MoneyUtil.format(marginSen) + " spare before payday.";
        }
        return "Fits your plan: " + MoneyUtil.format(marginSen) + " spare before payday, "
                + MoneyUtil.format(dailyRoomSen) + " a day.";
    }

    /** The arithmetic, shown under the verdict so every number can be checked. */
    public String workings() {
        if (!availableKnown) {
            return "available ? (set cash on hand or record your income)";
        }
        String s = "available " + MoneyUtil.plain(availableSen) + " - before payday " + MoneyUtil.plain(obligationsSen)
                + " - cost " + MoneyUtil.plain(costSen) + " = " + MoneyUtil.plain(marginSen)
                + " | " + daysToPayday + " days to payday | " + MoneyUtil.plain(dailyRoomSen) + " a day";
        if (goalDelayDays >= 0) {
            s += " | goal +" + goalDelayDays + " days";
        }
        return s;
    }

    /** Every number the explanation is allowed to use (for checking AI text). */
    public String facts() {
        // The instalment and income figures are included so the AI can cite the real reason for a CAUTION.
        return workings() + " " + explain() + " " + MoneyUtil.format(costSen) + " "
                + MoneyUtil.format(bnplNext30Sen) + " " + MoneyUtil.format(cycleIncomeSen);
    }

    public String getVerdict() {
        return verdict;
    }

    public String getItem() {
        return item;
    }

    public long getCostSen() {
        return costSen;
    }

    public long getMarginSen() {
        return marginSen;
    }

    public long getDailyRoomSen() {
        return dailyRoomSen;
    }

    public long getGoalDelayDays() {
        return goalDelayDays;
    }

    public int getDaysToPayday() {
        return daysToPayday;
    }

    public boolean isAvailableKnown() {
        return availableKnown;
    }

    public String[] getReasons() {
        String[] out = new String[reasonCount];
        for (int i = 0; i < reasonCount; i++) {
            out[i] = reasons[i];
        }
        return out;
    }
}
