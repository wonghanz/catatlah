package catatlah;

/**
 * Investing readiness. Decides the next step for spare money, always in this order:
 * 1 build a buffer (one month of spending, at least RM1,000), 2 clear late instalments,
 * 3 name one goal, 4 learn about investing.
 * It never recommends a product. Users under 18 get education only.
 */
public class FirstInk {

    public static final String BUILD_BUFFER = "BUILD_BUFFER";
    public static final String CLEAR_DEBT_FIRST = "CLEAR_DEBT_FIRST";
    public static final String SET_GOAL = "SET_GOAL";
    public static final String READY_TO_LEARN = "READY_TO_LEARN";

    public static final String[] STEPS = {BUILD_BUFFER, CLEAR_DEBT_FIRST, SET_GOAL, READY_TO_LEARN};
    public static final String[] LABELS = {"Build a one-month buffer", "Clear late instalments", "Name one goal",
            "Learn about investing"};

    /** BNM reports most Malaysians could not raise RM1,000 in an emergency, so that is the first milestone. */
    public static final long MIN_BUFFER_SEN = 100_000;

    private final String step;
    private final String message;
    private final boolean showInvestLink;
    private final boolean educationOnly;

    public FirstInk(long spendingLast30Sen, long emergencySavedSen, boolean lateInstalments, boolean hasGoal, int age) {
        long target = Math.max(MIN_BUFFER_SEN, spendingLast30Sen);
        boolean minor = age < 18;
        if (emergencySavedSen < target) {
            step = BUILD_BUFFER;
            message = "First, build a buffer of one month's spending (at least RM1,000.00). You need "
                    + MoneyUtil.format(target - emergencySavedSen) + " more.";
        } else if (lateInstalments) {
            step = CLEAR_DEBT_FIRST;
            message = "Clear late or overdue instalments before putting money anywhere else.";
        } else if (!hasGoal) {
            step = SET_GOAL;
            message = "Name one goal with a deadline so spare money has a purpose.";
        } else {
            step = READY_TO_LEARN;
            message = minor
                    ? "You are ready to learn how unit trusts and savings schemes work."
                    : "You are ready to learn about investing. Some schemes start from small amounts; check the "
                    + "current terms on myASNB (www.myasnb.com.my) before you decide.";
        }
        educationOnly = minor;
        showInvestLink = step.equals(READY_TO_LEARN) && !minor;
    }

    public String getStep() {
        return step;
    }

    public String getMessage() {
        return message;
    }

    public boolean isShowInvestLink() {
        return showInvestLink;
    }

    public boolean isEducationOnly() {
        return educationOnly;
    }

    /** Index of the current step (0..3); steps before it are done. */
    public int stepIndex() {
        for (int i = 0; i < STEPS.length; i++) {
            if (STEPS[i].equals(step)) {
                return i;
            }
        }
        return 0;
    }
}
