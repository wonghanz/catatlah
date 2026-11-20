package catatlah.test;

import catatlah.core.Money;
import catatlah.investing.FirstInk;
import catatlah.investing.FirstInk.Step;

import static catatlah.test.Check.*;

public class FirstInkTest {

    private static FirstInk.Input in(String spending, String saved, boolean late, boolean goal, int age) {
        return new FirstInk.Input(Money.myr(spending), Money.myr(saved), late, goal, age);
    }

    public void testStepsAreCheckedInOrder() {
        eq(Step.BUILD_BUFFER, FirstInk.decide(in("1200", "300", true, false, 21)).step());
        eq(Step.CLEAR_DEBT_FIRST, FirstInk.decide(in("1200", "1200", true, false, 21)).step());
        eq(Step.SET_GOAL, FirstInk.decide(in("1200", "1500", false, false, 21)).step());
        FirstInk.Result ready = FirstInk.decide(in("1200", "1500", false, true, 21));
        eq(Step.READY_TO_LEARN, ready.step());
        isTrue(ready.showInvestLink(), "adults see the link");
        eq(3, ready.done().size());
    }

    public void testBufferMessageShowsTheGap() {
        contains(FirstInk.decide(in("1200", "300", false, true, 21)).message(), "RM 900.00");
    }

    public void testNoSpendingHistoryStillNeedsTheRm1000Buffer() {
        FirstInk.Result r = FirstInk.decide(in("0", "0", false, true, 21));
        eq(Step.BUILD_BUFFER, r.step());
        contains(r.message(), "RM 1,000.00");
    }

    public void testMinorsGetEducationOnly() {
        FirstInk.Result r = FirstInk.decide(in("100", "1500", false, true, 16));
        eq(Step.READY_TO_LEARN, r.step());
        isFalse(r.showInvestLink(), "no investing link under 18");
        isTrue(r.educationOnly(), "education only");
    }

    public void testNeverNamesAProduct() {
        String m = FirstInk.decide(in("100", "1500", false, true, 25)).message().toLowerCase();
        notContains(m, "asb ");
        notContains(m, "buy ");
    }

    public void testSurplus() {
        eq(Money.myr("250.00"), FirstInk.surplus(Money.myr("2000"), Money.myr("500"), Money.myr("250"), Money.myr("1000")));
    }
}
