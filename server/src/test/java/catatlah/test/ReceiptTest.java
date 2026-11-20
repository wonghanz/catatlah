package catatlah.test;

import catatlah.core.Money;
import catatlah.receipts.ReceiptScanner;
import catatlah.receipts.ReceiptScanner.Verdict;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static catatlah.test.Check.*;

public class ReceiptTest {

    static final String GOOD = String.join("\n",
            "KEDAI MAKAN ALI",
            "No 12 Jalan Universiti",
            "Tax Invoice",
            "Date: 12/11/2026 13:05",
            "Nasi Ayam            9.50",
            "Teh Ais              2.50",
            "Roti Canai           1.80",
            "SUBTOTAL            13.80",
            "SST 6%               0.83",
            "Rounding            -0.03",
            "TOTAL               14.60",
            "CASH                20.00",
            "CHANGE               5.40");

    public void testReadsAMalaysianReceipt() {
        ReceiptScanner.Parsed p = ReceiptScanner.parse(GOOD, null);
        eq("KEDAI MAKAN ALI", p.merchant());
        eq(LocalDate.of(2026, 11, 12), p.date());
        eq(Money.myr("14.60"), p.total());
        eq(Money.myr("0.83"), p.tax());
        eq(Money.myr("-0.03"), p.rounding());
        eq(3, p.items().size());
        eq(Verdict.OCR_CONFIRMED, ReceiptScanner.decide(p, List.of(), false).verdict());
    }

    public void testSubtotalIsNeverTakenAsTheTotal() {
        ReceiptScanner.Parsed p = ReceiptScanner.parse("SHOP\nItem A 5.00\nSUB TOTAL 5.00\nGRAND TOTAL 5.30\nSST 0.30", null);
        eq(Money.myr("5.30"), p.total());
    }

    public void testItemsThatDoNotAddUpNeedReview() {
        String bad = GOOD.replace("TOTAL               14.60", "TOTAL               15.60");
        ReceiptScanner.Decision d = ReceiptScanner.decide(ReceiptScanner.parse(bad, null), List.of(), false);
        eq(Verdict.NEEDS_REVIEW, d.verdict());
        contains(String.join(" ", d.reasons()), "Items add up to RM 14.60");
    }

    public void testLowConfidenceNeedsReview() {
        ReceiptScanner.Parsed p = ReceiptScanner.parse(GOOD, Map.of(10, 0.5));
        eq(Verdict.NEEDS_REVIEW, ReceiptScanner.decide(p, List.of(), false).verdict());
    }

    public void testMissingTotalNeedsReview() {
        ReceiptScanner.Parsed p = ReceiptScanner.parse("SOME SHOP\n12/11/2026\nthank you", null);
        eq(null, p.total());
        eq(Verdict.NEEDS_REVIEW, ReceiptScanner.decide(p, List.of(), false).verdict());
    }

    public void testDuplicates() {
        ReceiptScanner.Parsed p = ReceiptScanner.parse(GOOD, null);
        eq(Verdict.DUPLICATE_SUSPECT, ReceiptScanner.decide(p, List.of(), true).verdict());
        ReceiptScanner.Known known = new ReceiptScanner.Known("Kedai Makan Ali", LocalDate.of(2026, 11, 12),
                Money.myr("14.60"));
        eq(Verdict.DUPLICATE_SUSPECT, ReceiptScanner.decide(p, List.of(known), false).verdict());
    }

    public void testDateFormatsAndMalayKeywords() {
        eq(LocalDate.of(2026, 11, 3), ReceiptScanner.parse("X SHOP\n03-11-2026\nJUMLAH 10.00", null).date());
        eq(LocalDate.of(2026, 11, 3), ReceiptScanner.parse("X SHOP\n3 Nov 2026\nJUMLAH 10.00", null).date());
        eq(LocalDate.of(2026, 11, 3), ReceiptScanner.parse("X SHOP\n03/11/26\nJUMLAH 10.00", null).date());
        eq(Money.myr("10.00"), ReceiptScanner.parse("X SHOP\n03/11/26\nJUMLAH 10.00", null).total());
        eq(Money.myr("1,234.50".replace(",", "")),
                ReceiptScanner.parse("X SHOP\nTOTAL RM 1,234.50", null).total());
    }
}
