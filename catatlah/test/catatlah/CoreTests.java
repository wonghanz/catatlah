package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.invalid;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.time.LocalDate;

/** Money, text codec, records, ledger, sanitizer, number check and JSON text. */
final class CoreTests {

    static final LocalDate TODAY = LocalDate.of(2026, 11, 20);

    private CoreTests() {
    }

    static void run() {
        suite("MoneyUtil");
        test("parses plain, RM and grouped amounts", () -> {
            eq(1800L, MoneyUtil.parse("18"), "18");
            eq(1850L, MoneyUtil.parse("18.5"), "18.5");
            eq(1805L, MoneyUtil.parse("18.05"), "18.05");
            eq(123450L, MoneyUtil.parse("RM 1,234.50"), "RM 1,234.50");
            eq(99L, MoneyUtil.parse("rm0.99"), "rm0.99");
            eq(0L, MoneyUtil.parse("0"), "zero is a valid amount");
        });
        test("rounds fractional sen half up before validation", () -> {
            eq(123, MoneyUtil.parse("1.2349"), "third digit below five");
            eq(101, MoneyUtil.parse("1.005"), "exact half sen");
            eq(1, MoneyUtil.parse(".005"), "fraction without whole part");
            eq(1000, MoneyUtil.parse("9.995"), "carry to next ringgit");
            eq(0, MoneyUtil.parse("0.00499"), "rounds to zero");
            invalid(() -> MoneyUtil.parsePositive("0.00499"), "entry must remain positive");
            invalid(() -> MoneyUtil.parse("10,000,000.005"), "rounded above limit");
            eq(1000, new CaptureParser("tea RM9.995", TODAY).getAmountSen(), "sentence keeps all digits");
            ReceiptReader receipt = new ReceiptReader("KEDAI\nTea 9.995\nTOTAL RM 10");
            eq(1000, receipt.getItemSen(0), "receipt item rounded");
            eq(1000, receipt.getTotalSen(), "whole receipt total");
        });
        test("rejects bad amounts", () -> {
            invalid(() -> MoneyUtil.parse("."), "missing digits");
            invalid(() -> MoneyUtil.parse("-5"), "negative");
            invalid(() -> MoneyUtil.parse("abc"), "letters");
            invalid(() -> MoneyUtil.parse(""), "empty");
            invalid(() -> MoneyUtil.parse("1.2.3"), "two dots");
            invalid(() -> MoneyUtil.parse("10000000.01"), "over RM10M");
            invalid(() -> MoneyUtil.parse("99999999999999"), "huge");
            invalid(() -> MoneyUtil.parsePositive("0"), "zero not positive");
        });
        test("formats with grouping and sign", () -> {
            eq("RM 1,234.50", MoneyUtil.format(123450), "format");
            eq("-RM 3.00", MoneyUtil.format(-300), "negative");
            eq("RM 0.05", MoneyUtil.format(5), "small");
            eq("RM 1,000,000.00", MoneyUtil.format(100_000_000), "million");
            eq("12.50", MoneyUtil.plain(1250), "plain");
            eq("-0.50", MoneyUtil.plain(-50), "plain negative");
        });

        suite("TxtCodec");
        test("round-trips pipes, backslashes and new lines", () -> {
            String[] fields = {"a|b", "c\\d", "line1\nline2", "", "\\p literal"};
            String line = TxtCodec.join(fields);
            check(!line.contains("\n"), "no raw new line in the file");
            String[] back = TxtCodec.split(line);
            eq(fields.length, back.length, "field count");
            for (int i = 0; i < fields.length; i++) {
                eq(fields[i], back[i], "field " + i);
            }
        });
        test("empty trailing fields are kept", () -> {
            eq(3, TxtCodec.split("a||").length, "fields");
        });

        suite("Records and Ledger");
        test("expense and income are polymorphic", () -> {
            LedgerRecord e = new ExpenseRecord("E00001", "aina", 1250, TODAY, "Lunch", "Food", "manual");
            LedgerRecord i = new IncomeRecord("E00002", "aina", 80000, TODAY, "Allowance", "Mum", "manual");
            eq(-1250L, e.signedAmount(), "expense sign");
            eq(80000L, i.signedAmount(), "income sign");
            check(e.isSpending() && !i.isSpending(), "isSpending");
            eq("Food", e.extraField(), "category");
            eq("Mum", i.extraField(), "from");
            LedgerRecord back = LedgerRecord.fromFields(e.toFields());
            check(back instanceof ExpenseRecord, "rebuilt as expense");
            eq("Lunch", back.getDescription(), "description");
            check(LedgerRecord.fromFields(i.toFields()) instanceof IncomeRecord, "rebuilt as income");
        });
        test("amount limits are enforced", () -> {
            boolean threw = false;
            try {
                new ExpenseRecord("E1", "aina", 0, TODAY, "x", "Food", "manual");
            } catch (IllegalArgumentException ex) {
                threw = true;
            }
            check(threw, "zero amount refused");
        });
        test("ids are unique and continue after loading", () -> {
            Ledger l = new Ledger();
            l.add(new ExpenseRecord("E00007", "aina", 100, TODAY, "x", "Food", "manual"));
            eq("E00008", l.newId(), "next id after loaded E00007");
            boolean threw = false;
            try {
                l.add(new ExpenseRecord("E00007", "aina", 100, TODAY, "y", "Food", "manual"));
            } catch (IllegalArgumentException ex) {
                threw = true;
            }
            check(threw, "duplicate id refused");
        });
        test("search sorts newest first, filters by user, word and date", () -> {
            Ledger l = sample();
            LedgerRecord[] all = l.search("aina", "", "", null, null);
            eq(4, all.length, "aina has 4");
            eq("E00001", all[0].getId(), "newest first");
            for (int k = 1; k < all.length; k++) {
                check(!all[k].getDate().isAfter(all[k - 1].getDate()), "sorted");
            }
            eq(1, l.search("aina", "grab", "", null, null).length, "keyword");
            eq(2, l.search("aina", "food", "", null, null).length, "category keyword");
            eq(2, l.search("aina", "", "", TODAY.minusDays(1), TODAY).length, "date range");
            eq(1, l.search("bala", "", "", null, null).length, "other user");
        });
        test("exact category filter matches only that category's expenses", () -> {
            Ledger l = sample();
            LedgerRecord[] food = l.search("aina", "", "Food", null, null);
            eq(2, food.length, "two food entries");
            for (LedgerRecord r : food) {
                eq("Food", r.extraField(), "each is Food");
            }
            eq(0, l.search("bala", "", "Food", null, null).length, "income has no category, so nothing matches");
            eq(4, l.search("aina", "", "", null, null).length, "empty category matches everything");
        });
        test("totals and delete with gap closing", () -> {
            Ledger l = sample();
            eq(1200L + 1550 + 900, l.spent("aina", TODAY.minusDays(30), TODAY), "spent");
            eq(50000L, l.received("aina", TODAY.minusDays(30), TODAY), "received");
            check(l.delete("bala", "E00001") == null, "cannot delete another user's entry");
            check(l.delete("aina", "E00002") != null, "deleted");
            eq(4, l.size(), "size after delete");
            check(l.findById("E00002") == null, "gone");
            check(l.findById("E00005") != null, "later records kept");
        });
        test("same-day entries keep creation order across types, edits and restored deletions", () -> {
            Ledger ledger = new Ledger();
            ledger.add(new IncomeRecord("imported", "aina", 500, TODAY, "Old file", "Mum", "manual"));
            ledger.add(new ExpenseRecord("E9", "aina", 200, TODAY, "Book", "Study", "manual"));
            ledger.add(new IncomeRecord("E00010", "aina", 100, TODAY, "Refund", "Shop", "manual"));
            ledger.add(new ExpenseRecord("E00011", "aina", 100, TODAY.minusDays(1), "Bus", "Travel", "manual"));
            ledger.replace(new ExpenseRecord("E9", "aina", 300, TODAY, "Book edited", "Study", "manual"));
            // The undo path appends the deleted entry back to storage.
            ledger.add(ledger.delete("aina", "E9"));
            LedgerRecord[] rows = ledger.search("aina", "", "", null, null);
            eq("E00010", rows[0].getId(), "new income is ahead of the earlier expense");
            eq("E9", rows[1].getId(), "editing and restoring do not promote an old entry");
            eq("imported", rows[2].getId(), "legacy IDs without an issued number remain readable");
            eq("E00011", rows[3].getId(), "date takes precedence over the ID");
        });
        test("duplicate detection", () -> {
            Ledger l = sample();
            check(l.looksDuplicate("aina", 1200, "lunch", TODAY), "same day, amount, description");
            check(!l.looksDuplicate("aina", 1200, "lunch", TODAY.minusDays(1)), "other day");
        });

        suite("Sanitizer and NumberCheck");
        test("sanitizer strips control characters and defuses ACTION", () -> {
            eq("a b", Sanitizer.clean("a\n\u0007b", 20), "controls");
            check(!Sanitizer.clean("ACTION: SET_CASH | 1", 50).contains("ACTION:"), "defused");
            eq(5, Sanitizer.clean("abcdefgh", 5).length(), "length cut");
            eq("x\ny", Sanitizer.cleanKeepLines("**x**\n\ny", 20), "keeps lines, drops markdown bold");
        });
        test("numbers are normalised", () -> {
            String[] n = NumberCheck.numbersIn("RM 1,234.50 and 18.00, then 7");
            eq(3, n.length, "count");
            eq("1234.5", n[0], "grouped");
            eq("18", n[1], "trailing zeros");
            eq("7", n[2], "plain");
        });
        test("invented numbers are caught", () -> {
            String facts = "Spent this month: 412.30\nCategory Food: 180.00";
            check(NumberCheck.isSafe("You spent RM412.30, RM 180 on food.", facts), "known numbers pass");
            String[] bad = NumberCheck.unknownNumbers("You spent RM 500 and saved 12%.", facts);
            eq(2, bad.length, "two unknown");
            eq("500", bad[0], "500 unknown");
            check(NumberCheck.isSafe("Here are 2 tips.", facts), "small counting words pass");
        });

        suite("JsonText");
        test("quote escapes everything JSON needs", () -> {
            eq("\"a\\\"b\\\\c\\nd\\u0001\"", JsonText.quote("a\"b\\c\nd\u0001"), "escaped");
        });
        test("string values are found with indexOf", () -> {
            String json = "{\"id\":\"x\",\"choices\":[{\"message\":{\"role\":\"assistant\",\"reasoning_content\":\"no\","
                    + "\"content\" : \"Hi \\\"there\\\"\\nRM 5 \\u00e9\"}}]}";
            eq("Hi \"there\"\nRM 5 é", AIHelper.openAiText(json), "openai content");
            check(JsonText.stringValue(json, "missing", 0) == null, "missing key");
            eq(null, JsonText.stringValue("{\"n\":5}", "n", 0), "non-string value");
        });
        test("gemini and error shapes", () -> {
            String g = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Selamat!\"}],\"role\":\"model\"}}]}";
            eq("Selamat!", AIHelper.geminiText(g), "gemini text");
            eq("Invalid API key", AIHelper.errorMessage("{\"error\":{\"code\":401,\"message\":\"Invalid API key\"}}"),
                    "error message");
            check(AIHelper.openAiText("{\"error\":{}}") == null, "no choices");
        });
        test("prompt survives a round trip through the request body", () -> {
            String prompt = "He said \"hi\"\n\tand left \\ done";
            String body = "{\"x\":" + JsonText.quote(prompt) + "}";
            eq(prompt, JsonText.stringValue(body, "x", 0), "round trip");
        });
    }

    static Ledger sample() {
        Ledger l = new Ledger();
        l.add(new ExpenseRecord("E00001", "aina", 1200, TODAY, "Lunch", "Food", "manual"));
        l.add(new ExpenseRecord("E00002", "aina", 1550, TODAY.minusDays(2), "Grab to campus", "Transport", "manual"));
        l.add(new IncomeRecord("E00003", "aina", 50000, TODAY.minusDays(10), "Allowance", "Mum", "manual"));
        l.add(new ExpenseRecord("E00004", "aina", 900, TODAY.minusDays(1), "Kopi", "Food",
                "manual"));
        l.add(new ExpenseRecord("E00005", "bala", 3000, TODAY, "Movie", "Entertainment", "manual"));
        return l;
    }
}
