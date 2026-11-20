package catatlah.decision;

import catatlah.core.Money;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The purchase verdict ladder (master plan section 7.1). Deterministic Java; no model is involved.
 *
 * <pre>
 * A = cash on hand (or income since payday minus spending since payday)
 * O = obligations due before the next payday (BNPL, bills, scheduled goal savings)
 * C = cost, P = days to payday (default 30), r = required daily goal savings (floor RM1/day)
 * M = A - O - C,  S = M / max(P,1),  d = ceil(C / r)
 * </pre>
 */
public final class PurchaseDecision {

    public static final String RULE_VERSION = "purchase-ladder-1";

    /** Severity order: a higher rank wins. */
    public enum Verdict {
        SAFE(0), CAUTION(1), DELAYS_GOAL(2), DEFER_TO_PAYDAY(3), OVER_BUDGET(4), INSUFFICIENT_DATA(5);

        public final int rank;

        Verdict(int rank) {
            this.rank = rank;
        }
    }

    /** Configurable defaults. These are starting points to tune, not evidence-based rules. */
    public record Thresholds(Money minDailyRoom, double cautionShareOfIncome, int goalDelayDays,
                             int deferWindowDays, double bnplShareOfIncome, double cautionRoomMultiplier) {
        public static Thresholds defaults(String currency) {
            return new Thresholds(Money.of(1000, currency), 0.15, 14, 7, 0.20, 1.5);
        }
    }

    public record Context(
            Money cost,
            Money cashOnHand,            // nullable
            Money incomeSincePayday,     // nullable
            Money spentSincePayday,      // nullable (treated as zero when income is known)
            Money obligationsBeforePayday,
            Integer daysToPayday,        // nullable -> 30
            Money requiredDailySavings,  // nullable -> no goal
            Money cycleIncome,           // nullable
            Money bnplNext30Days,
            Thresholds thresholds) {}

    public record Finding(Verdict verdict, String rule, String reason) {}

    public record Result(Verdict verdict, List<Finding> findings, Map<String, Object> numbers, String ruleVersion) {}

    /** One rule; each decides only its own question. */
    public abstract static class Rule {
        public abstract String id();

        public abstract Optional<Finding> evaluate(Context ctx, Numbers n);
    }

    /** Computed quantities shared by the rules. Money values are null when they cannot be computed. */
    public record Numbers(Money available, Money obligations, Money cost, int daysToPayday,
                          Money margin, Money dailyRoom, Long goalDelayDays) {}

    public static final class InsufficientDataRule extends Rule {
        public String id() { return "insufficient-data"; }

        public Optional<Finding> evaluate(Context ctx, Numbers n) {
            if (n.available() == null) {
                return Optional.of(new Finding(Verdict.INSUFFICIENT_DATA, id(),
                        "Cash on hand or income since payday is needed to check this."));
            }
            return Optional.empty();
        }
    }

    public static final class BudgetRule extends Rule {
        public String id() { return "budget"; }

        public Optional<Finding> evaluate(Context ctx, Numbers n) {
            if (n.margin() != null && n.margin().isNegative()) {
                return Optional.of(new Finding(Verdict.OVER_BUDGET, id(),
                        "This puts you " + n.margin().abs().display() + " short before payday."));
            }
            return Optional.empty();
        }
    }

    public static final class PaydayRule extends Rule {
        public String id() { return "payday"; }

        public Optional<Finding> evaluate(Context ctx, Numbers n) {
            if (n.margin() == null || n.margin().isNegative()) {
                return Optional.empty();
            }
            Thresholds t = ctx.thresholds();
            if (n.dailyRoom().lessThan(t.minDailyRoom()) && n.daysToPayday() <= t.deferWindowDays()) {
                return Optional.of(new Finding(Verdict.DEFER_TO_PAYDAY, id(),
                        "Payday is in " + n.daysToPayday() + " days; buying now leaves "
                                + n.dailyRoom().display() + " a day."));
            }
            return Optional.empty();
        }
    }

    public static final class GoalDelayRule extends Rule {
        public String id() { return "goal-delay"; }

        public Optional<Finding> evaluate(Context ctx, Numbers n) {
            if (n.goalDelayDays() != null && n.goalDelayDays() >= ctx.thresholds().goalDelayDays()) {
                return Optional.of(new Finding(Verdict.DELAYS_GOAL, id(),
                        "This pushes your goal back about " + n.goalDelayDays() + " days."));
            }
            return Optional.empty();
        }
    }

    public static final class CautionRule extends Rule {
        public String id() { return "caution"; }

        public Optional<Finding> evaluate(Context ctx, Numbers n) {
            if (n.margin() == null || n.margin().isNegative()) {
                return Optional.empty();
            }
            Thresholds t = ctx.thresholds();
            boolean thinBuffer = ctx.cycleIncome() != null && ctx.cycleIncome().isPositive()
                    && n.margin().sen() < Math.round(ctx.cycleIncome().sen() * t.cautionShareOfIncome());
            long roomFloor = Math.round(t.minDailyRoom().sen() * t.cautionRoomMultiplier());
            boolean thinDaily = n.dailyRoom().sen() < roomFloor;
            if (thinBuffer || thinDaily) {
                return Optional.of(new Finding(Verdict.CAUTION, id(),
                        "Affordable, but it leaves " + n.margin().display() + " spare before payday."));
            }
            return Optional.empty();
        }
    }

    public static final class BnplLoadRule extends Rule {
        public String id() { return "bnpl-load"; }

        public Optional<Finding> evaluate(Context ctx, Numbers n) {
            if (ctx.cycleIncome() == null || !ctx.cycleIncome().isPositive() || ctx.bnplNext30Days() == null) {
                return Optional.empty();
            }
            long limit = Math.round(ctx.cycleIncome().sen() * ctx.thresholds().bnplShareOfIncome());
            if (ctx.bnplNext30Days().sen() > limit) {
                return Optional.of(new Finding(Verdict.CAUTION, id(),
                        "Instalments due in the next 30 days are " + ctx.bnplNext30Days().display()
                                + ", a large share of your income."));
            }
            return Optional.empty();
        }
    }

    private final List<Rule> rules;

    public PurchaseDecision() {
        this.rules = List.of(new InsufficientDataRule(), new BudgetRule(), new PaydayRule(),
                new GoalDelayRule(), new CautionRule(), new BnplLoadRule());
    }

    public Result decide(Context ctx) {
        if (ctx.cost() == null || !ctx.cost().isPositive()) {
            throw new IllegalArgumentException("Cost must be a positive amount");
        }
        Numbers n = compute(ctx);
        List<Finding> findings = new ArrayList<>();
        for (Rule rule : rules) {
            rule.evaluate(ctx, n).ifPresent(findings::add);
        }
        Verdict verdict = findings.stream()
                .map(Finding::verdict)
                .max(Comparator.comparingInt(v -> v.rank))
                .orElse(Verdict.SAFE);
        findings.sort(Comparator.comparingInt((Finding f) -> f.verdict().rank).reversed());
        return new Result(verdict, findings, numbersMap(n), RULE_VERSION);
    }

    static Numbers compute(Context ctx) {
        String cur = ctx.cost().currency();
        Money available = ctx.cashOnHand();
        if (available == null && ctx.incomeSincePayday() != null) {
            Money spent = ctx.spentSincePayday() == null ? Money.zero(cur) : ctx.spentSincePayday();
            available = ctx.incomeSincePayday().minus(spent);
        }
        Money obligations = ctx.obligationsBeforePayday() == null ? Money.zero(cur) : ctx.obligationsBeforePayday();
        int days = ctx.daysToPayday() == null ? 30 : Math.max(0, ctx.daysToPayday());
        Money margin = available == null ? null : available.minus(obligations).minus(ctx.cost());
        Money dailyRoom = margin == null ? null : margin.dividedBy(Math.max(days, 1));
        Long delay = null;
        if (ctx.requiredDailySavings() != null && ctx.requiredDailySavings().isPositive()) {
            long r = Math.max(100, ctx.requiredDailySavings().sen()); // floor RM1/day
            delay = (ctx.cost().sen() + r - 1) / r;
        }
        return new Numbers(available, obligations, ctx.cost(), days, margin, dailyRoom, delay);
    }

    private static Map<String, Object> numbersMap(Numbers n) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("available", n.available() == null ? null : n.available().plain());
        m.put("obligations", n.obligations().plain());
        m.put("cost", n.cost().plain());
        m.put("daysToPayday", n.daysToPayday());
        m.put("margin", n.margin() == null ? null : n.margin().plain());
        m.put("dailyRoom", n.dailyRoom() == null ? null : n.dailyRoom().plain());
        m.put("goalDelayDays", n.goalDelayDays());
        m.put("currency", n.cost().currency());
        return m;
    }

    /** Template explanation used when no model is available (L3 fallback). Uses only computed numbers. */
    public static String explain(Result r) {
        Object margin = r.numbers().get("margin");
        Object room = r.numbers().get("dailyRoom");
        String cur = String.valueOf(r.numbers().get("currency"));
        String prefix = "MYR".equals(cur) ? "RM " : cur + " ";
        return switch (r.verdict()) {
            case INSUFFICIENT_DATA -> "I need your cash on hand or income since payday to check this.";
            case OVER_BUDGET -> "Not yet: this puts you " + prefix + stripSign(margin) + " short before payday.";
            case DEFER_TO_PAYDAY -> "Wait for payday in " + r.numbers().get("daysToPayday")
                    + " days; buying now leaves " + prefix + room + " a day.";
            case DELAYS_GOAL -> "You can afford it, but it pushes your goal back about "
                    + r.numbers().get("goalDelayDays") + " days.";
            case CAUTION -> "Affordable, but it leaves " + prefix + margin + " spare before payday.";
            case SAFE -> "Fits your plan: " + prefix + margin + " spare before payday, "
                    + prefix + room + " a day.";
        };
    }

    private static String stripSign(Object value) {
        String s = String.valueOf(value);
        return s.startsWith("-") ? s.substring(1) : s;
    }
}
