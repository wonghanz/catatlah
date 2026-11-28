package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.contains;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/** Whole sessions typed through Scanner, then the .txt files read back. */
final class EndToEndTests {

    private static final LocalDate TODAY = CoreTests.TODAY;

    private EndToEndTests() {
    }

    static String session(Path data, Path config, String... lines) {
        String input = String.join("\n", lines) + "\n";
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        int code = Main.run(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), out, data, config, TODAY,
                false, false);
        eq(0, code, "exit code");
        return buffer.toString(StandardCharsets.UTF_8);
    }

    static String read(Path file) throws Exception {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    static void run() throws Exception {
        Path root = TestRunner.tempDir("e2e");
        Path data = root.resolve("data");
        Path noConfig = root.resolve("config.txt");
        try {
            suite("End to end: a student's whole session (AI off)");
            String[] script = {
                    "2", "aina", "Pass1234", "Pass1234",
                    "14", "1", "500", "2", "25", "3", "800", "0",
                    "2", "8.50", "Kopi and kuih", "1", "",
                    "3", "300", "Allowance", "Mum", "",
                    "1", "grab 15.50 yesterday", "n", "y",
                    "4",
                    "5", "grab", "n",
                    "6", "E00001", "9.00", "", "", "n", "y",
                    "7", "E00003", "y",
                    "8",
                    "10", "90", "me, Ali, Bala", "y", "1", "y", "Dinner", "y",
                    "11", "2", "R0001", "", "y", "2", "R0001", "ms", "y", "2", "R0001", "3", "R0002", "y", "0",
                    "12", "1", "Shopee PayLater", "60", "3", "2026-11-24", "0",
                    "13", "KEDAI MAMAK ALI", "Tax Invoice", "Date: 15/11/2026", "Nasi Lemak Ayam 7.50",
                    "Teh Tarik 2.80", "SST 6% 0.62", "Rounding -0.02", "TOTAL RM 10.90", "CASH 20.00", "END", "y", "y",
                    "9", "Laptop", "3000",
                    "15",
                    "16", "lunch 9.90 mee goreng", "y", "how much did I spend", "",
                    "17", "",
                    "18", "",
                    "19", "3", "Pass1234", "Newpass99", "Newpass99",
                    "0",
                    "0"};
            String out = session(data, noConfig, script);

            test("the front page goes straight to sign up, no admin step", () -> {
                check(!out.toLowerCase().contains("admin"), "no admin anywhere");
                contains(out, "account created. Welcome!", "signed up");
                String users = read(data.resolve(DataStore.USERS));
                contains(users, "aina|pbkdf2$", "users.txt row: username|password hash|created");
                check(!users.contains("Pass1234") && !users.contains("Newpass99"), "no plain passwords on disk");
            });
            test("entries are written, edited, deleted and undone", () -> {
                contains(out, "written E00001", "manual expense");
                contains(out, "Put back:", "undo of the delete");
                String entries = read(data.resolve(DataStore.ENTRIES));
                contains(entries, "E00001|aina|EXPENSE|900|Food|Kopi and kuih|2026-11-20|manual", "edited to 9.00");
                contains(entries, "E00002|aina|INCOME|30000|Mum|Allowance|2026-11-20|manual", "income");
                contains(entries, "E00003|aina|EXPENSE|1550|Transport|Grab|2026-11-19|sentence", "sentence, yesterday");
                contains(entries, "|3000|Food|Dinner (split)|2026-11-20|split", "my share of the bill");
                contains(entries, "|1090|Food|KEDAI MAMAK ALI|2026-11-15|receipt", "receipt");
                contains(entries, "|990|Food|Lunch mee goreng|2026-11-20|companion", "companion entry");
            });
            test("cash on hand follows today's entries", () -> {
                // 500 - 9.00 + 300 - 30 (split) + 30 (Bala paid back) - 9.90 (lunch)
                contains(read(data.resolve(DataStore.PROFILES)), "aina|78110|25|80000|", "cash 781.10");
            });
            test("split bill, owed money and the reminder cap", () -> {
                contains(out, "Ali pays me RM 30.00", "transfer");
                contains(out, "Hai Ali", "Malay reminder");
                contains(out, "already reminded Ali 2 times this week", "third reminder refused");
                String rec = read(data.resolve(DataStore.RECEIVABLES));
                contains(rec, "R0001|aina|Ali|3000|Dinner|2026-11-27|OPEN|2026-11-20,2026-11-20", "two reminders");
                contains(rec, "R0002|aina|Bala|3000|Dinner|2026-11-27|PAID|", "paid back");
            });
            test("instalments, receipt, verdict and First Ink", () -> {
                contains(out, "3 payment(s) of RM 60.00 added", "plan added");
                String inst = read(data.resolve(DataStore.INSTALMENTS));
                contains(inst, "B0003|aina|Shopee PayLater|6000|2027-01-24|false", "third month");
                contains(out, "Receipt: OCR_CONFIRMED", "receipt verdict");
                contains(out, "Verdict: OVER_BUDGET", "laptop verdict");
                contains(out, "before payday 60.00", "instalment counted before payday");
                contains(out, "[>] 1. Build a one-month buffer", "first ink step");
            });
            test("companion works without AI and every reply is logged", () -> {
                contains(out, "Companion: I read that as an entry:", "rule reply");
                contains(out, "Companion: This month you spent", "summary reply");
                String log = read(data.resolve(DataStore.AI_LOG));
                contains(log, "|aina|chat|FALLBACK|", "chat logged");
                contains(log, "|aina|verdict|FALLBACK|", "verdict logged");
                contains(log, "|aina|reminder|FALLBACK|", "reminder logged");
                contains(log, "|aina|monthly_note|FALLBACK|", "note logged");
            });
            test("reports are saved as text files", () -> {
                Path report = data.resolve("reports").resolve("aina-report-2026-11.txt");
                Path wrap = data.resolve("reports").resolve("aina-spendwrap-2026-11.txt");
                check(Files.exists(report) && Files.exists(wrap), "both files");
                String r = read(report);
                contains(r, "Money out", "report body");
                contains(r, "KEDAI MAMAK ALI", "entries listed");
                String w = read(wrap);
                contains(w, "SPEND WRAP", "card");
                check(!w.contains("RM "), "no ringgit on the shareable card");
            });
            test("the audit chain is intact after the session", () -> {
                AuditLog log = new AuditLog(data.resolve(DataStore.AUDIT));
                contains(log.verify(), "chain intact", "verify");
                String audit = read(data.resolve(DataStore.AUDIT));
                contains(audit, "|aina|UNDO|DELETE E00003|", "undo recorded");
                contains(audit, "|aina|PASSWORD_CHANGED|", "password change recorded");
            });
            test("everything reloads into a new run", () -> {
                LedgerApp app = new LedgerApp(data, AIConfig.disabled("test"), TODAY);
                eq(0, app.getStore().getWarnings().length, "clean load");
                eq(6, app.countEntries("aina"), "six entries");
                eq(2, app.getReceivables().countForUser("aina"), "two owed records");
                eq(3, app.getInstalments().countForUser("aina"), "three instalments");
                eq(78110L, app.getProfiles().find("aina").getCashOnHandSen(), "cash");
                PurchaseCheck pc = app.purchaseCheck(app.getUsers().find("aina"), "Shoes", 20000);
                eq(PurchaseCheck.SAFE, pc.getVerdict(), "781.10 - 60 - 200 leaves plenty for 5 days");
            });

            suite("End to end: second run");
            String out2 = session(data, noConfig,
                    "1", "aina", "Newpass99", "4", "0",
                    "1", "aina", "wrong1111", "1", "aina", "wrong2222", "1", "aina", "wrong3333",
                    "1", "aina", "wrong4444", "1", "aina", "wrong5555",
                    "1", "aina", "Newpass99", "0",
                    "1", "ghost", "whatever1",
                    "0");
            test("the new password works and the page is still there", () -> {
                contains(out2, "Welcome, aina.", "logged in");
                contains(out2, "Kopi and kuih", "entry on the page");
                contains(out2, "-RM 9.00", "edited amount");
            });
            test("wrong passwords are refused but never lock the account", () -> {
                contains(out2, "Wrong username or password.", "wrong");
                check(!out2.contains("Too many"), "no lockout message");
                check(out2.split("Welcome, aina\\.", -1).length - 1 >= 2, "right password still works after 5 wrong");
                contains(read(data.resolve(DataStore.AUDIT)), "|aina|LOGIN_FAILED|", "failures audited");
            });

            suite("End to end: the users table");
            String out3 = session(data, noConfig,
                    "2", "aina", "Other123", "Other123",
                    "2", "ben", "Benpass12", "Benpass12", "0",
                    "1", "ben", "Benpass12", "0", "0");
            test("a taken username is refused and a second person signs up", () -> {
                contains(out3, "That username is taken.", "taken");
                String users = read(data.resolve(DataStore.USERS));
                contains(users, "ben|pbkdf2$", "ben's row");
                eq(2, users.split("\n").length - 1, "two rows under the header");
                check(!users.contains("Benpass12") && !users.contains("Other123"), "no plain passwords");
            });
            test("each person sees only their own lines", () -> {
                LedgerApp again = new LedgerApp(data, AIConfig.disabled("t"), TODAY);
                check(again.countEntries("aina") > 0, "aina has lines");
                eq(0, again.countEntries("ben"), "ben starts with an empty book");
            });

            suite("End to end: input that stops early");
            test("end of input saves and exits cleanly", () -> {
                String o = session(data, noConfig, "1", "aina");
                contains(o, "(input ended)", "noticed");
                contains(o, "Your ledger is saved", "saved");
            });
            test("bad input is asked again, not crashed on", () -> {
                String o = session(data, noConfig, "1", "aina", "Newpass99", "abc", "99", "2", "12.3.45", "-3", "RM 4.20",
                        "Teh", "9", "1", "31/02/2026", "", "8", "0", "0");
                contains(o, "Please enter a whole number from 0 to 19", "menu");
                contains(o, "is not a valid amount", "money");
                contains(o, "Use a date like", "date");
                contains(o, "written E", "then it works");
                contains(o, "Removed the entry you added", "undo of an add");
            });
        } finally {
            TestRunner.deleteTree(root);
        }

        Path aiRoot = TestRunner.tempDir("e2e-ai");
        try (FakeAi fake = new FakeAi()) {
            suite("End to end: companion with an AI service");
            Path config = fake.config(aiRoot, "openai", 5);
            fake.replyOpenAi("Got it, RM12 for lunch today.\nACTION: ADD_EXPENSE | 12 | Chicken rice | Food | 2026-11-20");
            String out = session(aiRoot.resolve("data"), config,
                    "2", "sam", "Pass1234", "Pass1234",
                    "16", "record lunch RM12 chicken rice", "y", "",
                    "0", "0");
            test("AI text is shown, its suggestion confirmed and saved", () -> {
                contains(out, "AI: on | style openai | model test-model | key ****1234", "status, key masked");
                contains(out, "Companion: Got it, RM12 for lunch today.", "AI words");
                contains(out, "Add expense RM 12.00 'Chicken rice' (Food) on 2026-11-20. Do it?", "proposal");
                contains(read(aiRoot.resolve("data").resolve(DataStore.ENTRIES)), "|1200|Food|Chicken rice|2026-11-20|companion",
                        "saved");
                contains(read(aiRoot.resolve("data").resolve(DataStore.AI_LOG)), "|sam|chat|AI|Got it", "logged as AI");
                contains(fake.lastBody, "record lunch RM12 chicken rice", "user message sent");
                contains(fake.lastBody, "<data>", "user data fenced");
            });
            test("the AI usage count is saved", () -> {
                contains(read(aiRoot.resolve("data").resolve(DataStore.USAGE)), "sam|2026-11-20|1", "one reply used");
            });
        } finally {
            TestRunner.deleteTree(aiRoot);
        }

        Path demoRoot = TestRunner.tempDir("e2e-demo");
        try {
            suite("Test account from config.txt (DEMO_USERNAME / DEMO_PASSWORD)");
            Path demoData = demoRoot.resolve("data");
            test("test / 12345678 is made once, with a month of sample data", () -> {
                LedgerApp app = new LedgerApp(demoData, AIConfig.disabled("t"), TODAY);
                check(DemoAccount.ensure(app, "test", "12345678"), "created");
                check(!DemoAccount.ensure(app, "test", "12345678"), "not twice");
                check(!DemoAccount.ensure(app, "", ""), "off when empty");
                check(app.countEntries("test") >= 8, "sample entries");
                eq(2, app.getReceivables().countForUser("test"), "owed");
                eq(3, app.getInstalments().countForUser("test"), "instalments");
                eq(48000L, app.getProfiles().find("test").getCashOnHandSen(), "cash");
                String users = read(demoData.resolve(DataStore.USERS));
                contains(users, "test|pbkdf2$", "row in users.txt");
                check(!users.contains("12345678"), "password only as a hash");
            });
            test("the AI gets the worked-out figures, so it never has to calculate", () -> {
                LedgerApp app = new LedgerApp(demoData, AIConfig.disabled("t"), TODAY);
                String f = app.facts(app.getUsers().find("test"));
                contains(f, "Spent today: 8.50 in 1 lines", "today");
                long month = app.getLedger().spent("test", TODAY.withDayOfMonth(1), TODAY);
                contains(f, "Budget left this month: " + MoneyUtil.plain(90000 - month), "budget left");
                contains(f, "Budget used: " + Math.round(month * 100.0 / 90000) + "%", "budget used");
                contains(f, "Days left in this month: 10", "days left in November");
                contains(f, "still needed 2550.00", "goal still needed");
                check(NumberCheck.isSafe("You have RM " + MoneyUtil.plain(90000 - month) + " of your budget left.", f),
                        "a reply quoting the budget left now passes the number check");
            });
            test("the test account logs in like anyone else", () -> {
                String o = session(demoData, demoRoot.resolve("none.txt"), "1", "test", "12345678", "0", "0");
                contains(o, "Welcome, test.", "logged in");
                LedgerApp again = new LedgerApp(demoData, AIConfig.disabled("t"), TODAY);
                check(!DemoAccount.ensure(again, "test", "12345678"), "still not twice after a restart");
                eq(1, again.getUsers().size(), "one account");
            });
        } finally {
            TestRunner.deleteTree(demoRoot);
        }
    }
}
