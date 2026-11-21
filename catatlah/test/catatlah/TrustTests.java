package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.invalid;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.nio.file.Path;
import java.time.LocalDate;

/**
 * The trust guarantees added after the money audit: a formatted amount can never be read as RM 1.00,
 * a Malaysian receipt's total is found even when it shares a line with the date or mentions SST,
 * service charge is not lost, undo puts the real cash figure back, and percentages add up to 100.
 */
final class TrustTests {

    private static final LocalDate TODAY = CoreTests.TODAY;

    private TrustTests() {
    }

    private static ReceiptReader receipt(String... lines) {
        return new ReceiptReader(String.join("\n", lines));
    }

    static void run() {
        suite("Capture: formatted amounts");
        test("a comma-grouped amount is read in full, not cut at the comma", () -> {
            CaptureParser p = new CaptureParser("lunch RM 1,234.50", TODAY);
            eq(123450L, p.getAmountSen(), "RM 1,234.50 is 123450 sen (was 100 before the fix)");
            eq("Lunch", p.getDescription(), "the amount is not left in the description");
            eq(null, p.getQuestion(), "one clear amount, no question");
        });
        test("thousands separators work in both marked and unmarked amounts", () -> {
            eq(100000L, new CaptureParser("RM 1,000 rent", TODAY).getAmountSen(), "RM 1,000");
            eq(1234567L, new CaptureParser("lunch RM 12,345.67", TODAY).getAmountSen(), "RM 12,345.67");
            eq(123450L, new CaptureParser("saved 1,234.50 today", TODAY).getAmountSen(), "unmarked 1,234.50");
        });
        test("two amounts marked with RM are asked about, never silently added up", () -> {
            CaptureParser p = new CaptureParser("lunch RM 18 then kopi RM 5", TODAY);
            eq(1800L, p.getAmountSen(), "the first marked amount is the draft");
            check(p.getQuestion() != null, "a question about which amount is the total");
            check(p.getQuestion().contains("RM 18.00"), "the question names the amount: " + p.getQuestion());
        });
        test("plain numbers with no currency mark still ask", () -> {
            CaptureParser p = new CaptureParser("nasi lemak 8 and teh tarik 3", TODAY);
            check(p.getQuestion() != null, "asks instead of guessing");
        });

        suite("Receipt: Malaysian totals");
        test("a date and the total on the same line still give the total", () -> {
            ReceiptReader r = receipt("KEDAI MAMAK ALI", "Date: 15/11/2026  TOTAL RM 10.90", "Chicken Rice 10.90");
            eq(1090L, r.getTotalSen(), "total was lost before the fix");
            eq(LocalDate.of(2026, 11, 15), r.getDate(), "date");
            eq("OCR_CONFIRMED", r.check(null, "aina"), "items match the total");
        });
        test("a total that mentions SST stays the total, not the tax", () -> {
            ReceiptReader r = receipt("RESTORAN ALI", "15/11/2026", "Nasi Lemak 6.00", "TOTAL (incl SST) 7.50");
            eq(750L, r.getTotalSen(), "total found");
            eq(0L, r.getTaxSen(), "not counted as tax");
        });
        test("nett prices that already include SST are accepted", () -> {
            ReceiptReader r = receipt("RESTORAN ALI", "15/11/2026", "Nasi Lemak 7.50", "TOTAL (incl SST) 7.50");
            eq("OCR_CONFIRMED", r.check(null, "aina"), "items equal the total, which is valid");
        });
        test("a service charge is added to the items, not dropped", () -> {
            ReceiptReader r = receipt("RESTORAN NAM SENG", "15/11/2026", "Chicken Rice 60.00", "Teh Tarik 10.00",
                    "SERVICE CHARGE 10% 7.00", "SST 6% 4.20", "TOTAL 81.20");
            eq(8120L, r.getTotalSen(), "total");
            eq(700L, r.getServiceChargeSen(), "service charge");
            eq(420L, r.getTaxSen(), "sst");
            eq("OCR_CONFIRMED", r.check(null, "aina"), "6000 + 1000 + 700 + 420 = 8120");
        });
        test("an SST line marked 'included' is recorded but not added twice", () -> {
            ReceiptReader r = receipt("KEDAI SINAR", "15/11/2026", "Nasi Lemak 7.50", "SST (included) 0.43",
                    "TOTAL 7.50");
            eq(750L, r.getTotalSen(), "total");
            eq(43L, r.getTaxSen(), "tax is still reported");
            eq("OCR_CONFIRMED", r.check(null, "aina"), "the tax is already inside the total");
        });
        test("a subtotal line never becomes the total", () -> {            ReceiptReader r = receipt("KEDAI SINAR", "15/11/2026", "Chicken Rice 50.00", "Subtotal 50.00",
                    "SST 6% 3.00", "TOTAL 53.00");
            eq(5300L, r.getTotalSen(), "the real total, not the subtotal");
            eq(300L, r.getTaxSen(), "sst");
            eq("OCR_CONFIRMED", r.check(null, "aina"), "5000 + 300 = 5300");
        });
        test("a receipt already recorded is a duplicate even with double spaces in the shop name", () -> {
            Ledger ledger = new Ledger();
            ledger.add(new ExpenseRecord("E00001", "aina", 1090, LocalDate.of(2026, 11, 15),
                    Sanitizer.clean("KEDAI  MAMAK ALI", 60), "Food", "receipt"));
            ReceiptReader r = receipt("KEDAI  MAMAK ALI", "15/11/2026", "TOTAL 10.90");
            eq("DUPLICATE_SUSPECT", r.check(ledger, "aina"), "same shop, date and amount");
        });

        suite("Money: undo, split and percentages");
        test("undoing an expense gives back the cash it had, not the clamped sum", () -> {
            Path data = TestRunner.tempDir("trust-undo");
            try {
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("test"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                Profile p = app.getProfiles().forUser("aina");
                p.setCashOnHandSen(1000);
                app.profileChanged(u, "test");
                app.addEntry(u, app.newExpense(u, 3000, TODAY, "Big lunch", "Food", "manual"));
                eq(0L, app.getProfiles().find("aina").getCashOnHandSen(), "cash stops at zero");
                app.undo(u);
                eq(1000L, app.getProfiles().find("aina").getCashOnHandSen(), "undo puts RM10.00 back, not RM30.00");
            } finally {
                TestRunner.deleteTree(data);
            }
        });
        test("undoing a delete restores the cash the user had", () -> {
            Path data = TestRunner.tempDir("trust-delete");
            try {
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("test"), TODAY);
                User u = app.register("aina", "password123".toCharArray());
                Profile p = app.getProfiles().forUser("aina");
                p.setCashOnHandSen(5000);
                app.profileChanged(u, "test");
                LedgerRecord e = app.newExpense(u, 250, TODAY, "Teh", "Food", "manual");
                app.addEntry(u, e);
                eq(4750L, app.getProfiles().find("aina").getCashOnHandSen(), "cash after the expense");
                app.deleteEntry(u, e.getId());
                eq(5000L, app.getProfiles().find("aina").getCashOnHandSen(), "cash after the delete");
                app.undo(u);
                eq(4750L, app.getProfiles().find("aina").getCashOnHandSen(), "undo of the delete");
            } finally {
                TestRunner.deleteTree(data);
            }
        });
        test("a split total must be more than zero", () -> {
            String[] two = {"me", "Ali"};
            int[] half = {50, 50};
            invalid(() -> SplitBill.percentShares(0, two, half), "zero total");
            invalid(() -> SplitBill.percentShares(-100, two, half), "negative total");
        });
        test("a 0% share is allowed and the shares still add up", () -> {
            long[] shares = SplitBill.percentShares(1000, new String[]{"me", "Ali"}, new int[]{0, 100});
            eq(0L, shares[0], "my share");
            eq(1000L, shares[1], "Ali's share");
        });
        test("category percentages add up to exactly 100", () -> {
            CategoryTotals six = new CategoryTotals();
            for (int i = 0; i < 6; i++) {
                six.add("C" + i, 100);
            }
            six.sortDescending();
            eq(100, sum(six), "six equal categories (was 102)");
            CategoryTotals three = new CategoryTotals();
            three.add("Food", 500);
            three.add("Transport", 250);
            three.add("Bills", 250);
            three.sortDescending();
            eq(100, sum(three), "three categories (was 99)");
            CategoryTotals one = new CategoryTotals();
            one.add("Food", 900);
            eq(100, sum(one), "one category");
        });
    }

    private static int sum(CategoryTotals totals) {
        int sum = 0;
        for (int i = 0; i < totals.size(); i++) {
            sum += totals.percent(i);
        }
        return sum;
    }
}
