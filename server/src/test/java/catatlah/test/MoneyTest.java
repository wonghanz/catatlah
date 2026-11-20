package catatlah.test;

import catatlah.core.Money;

import java.math.BigDecimal;

import static catatlah.test.Check.*;

public class MoneyTest {

    public void testParsesCommonForms() {
        eq(1850L, Money.myr("18.50").sen());
        eq(1850L, Money.myr("18.5").sen());
        eq(1800L, Money.myr("18").sen());
        eq(123450L, Money.myr("RM 1,234.50").sen());
        eq(-300L, Money.myr("-3.00").sen());
        eq(0L, Money.myr("0").sen());
    }

    public void testRejectsAnythingThatIsNotAPlainAmount() {
        fails(IllegalArgumentException.class, () -> Money.myr("12.345"));
        fails(IllegalArgumentException.class, () -> Money.myr("abc"));
        fails(IllegalArgumentException.class, () -> Money.myr(""));
        fails(IllegalArgumentException.class, () -> Money.myr(null));
        fails(IllegalArgumentException.class, () -> Money.myr("1e5"));
        fails(IllegalArgumentException.class, () -> Money.fromDecimal(new BigDecimal("1.005"), "MYR"));
        fails(IllegalArgumentException.class, () -> Money.of(1, "myr"));
    }

    public void testDisplayAndPlain() {
        eq("RM 1,234.50", Money.myr("1234.5").display());
        eq("-RM 3.00", Money.myr("-3").display());
        eq("USD 10.00", Money.parse("10", "USD").display());
        eq("18.50", Money.myr("18.5").plain());
    }

    public void testArithmeticIsExactAndCurrencySafe() {
        Money a = Money.myr("0.10");
        Money total = Money.zero("MYR");
        for (int i = 0; i < 10; i++) {
            total = total.plus(a);
        }
        eq(Money.myr("1.00"), total);
        eq(Money.myr("33.33"), Money.myr("100").dividedBy(3));
        eq(Money.myr("-0.34"), Money.myr("-1.00").dividedBy(3));
        fails(IllegalArgumentException.class, () -> Money.myr("1").plus(Money.parse("1", "USD")));
        fails(ArithmeticException.class, () -> Money.myr("1").dividedBy(0));
        isTrue(Money.myr("1").lessThan(Money.myr("2")), "1 < 2");
    }
}
