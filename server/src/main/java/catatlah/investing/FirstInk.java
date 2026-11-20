package catatlah.investing;

import catatlah.core.Money;

import java.util.List;

/**
 * Investing readiness ("First Ink"). Decides the next step for spare money, in a fixed order.
 * It never recommends a product. The investing step only explains and links out to myASNB,
 * and users under 18 see education only.
 */
public final class FirstInk {

    public enum Step { BUILD_BUFFER, CLEAR_DEBT_FIRST, SET_GOAL, READY_TO_LEARN }

    public record Input(Money monthlySpending, Money emergencySaved, boolean bnplLateOrOverdue,
                        boolean hasActiveGoal, int age) {}

    public record Result(Step step, String message, boolean showInvestLink, boolean educationOnly,
                         List<Step> done) {}

    private FirstInk() {}

    /** The first milestone: BNM reports most Malaysians could not raise RM1,000 in an emergency. */
    public static final long MIN_BUFFER_SEN = 100_000;

    public static Result decide(Input in) {
        boolean minor = in.age() < 18;
        Step step;
        String message;
        // With little or no spending history, one month of spending would be zero; keep a RM1,000 floor.
        Money target = in.monthlySpending().sen() < MIN_BUFFER_SEN
                ? Money.of(MIN_BUFFER_SEN, in.monthlySpending().currency()) : in.monthlySpending();
        if (in.emergencySaved().lessThan(target)) {
            Money gap = target.minus(in.emergencySaved());
            step = Step.BUILD_BUFFER;
            message = "First, build a buffer of one month's spending (at least RM1,000). You need "
                    + gap.display() + " more.";
        } else if (in.bnplLateOrOverdue()) {
            step = Step.CLEAR_DEBT_FIRST;
            message = "Clear late or overdue instalments before putting money elsewhere.";
        } else if (!in.hasActiveGoal()) {
            step = Step.SET_GOAL;
            message = "Name one goal with a deadline so spare money has a purpose.";
        } else {
            step = Step.READY_TO_LEARN;
            message = minor
                    ? "You are ready to learn how unit trusts and savings schemes work."
                    : "You are ready to learn about investing. Some schemes start from small amounts; check the "
                    + "current terms on myASNB before you decide.";
        }
        List<Step> order = List.of(Step.values());
        List<Step> done = order.subList(0, order.indexOf(step));
        return new Result(step, message, step == Step.READY_TO_LEARN && !minor, minor, done);
    }

    /** Spare money: income minus bills, the next 30 days of instalments and average spending. */
    public static Money surplus(Money income, Money bills, Money instalments30, Money averageSpending) {
        return income.minus(bills).minus(instalments30).minus(averageSpending);
    }
}
