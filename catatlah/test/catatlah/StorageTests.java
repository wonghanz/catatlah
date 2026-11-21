package catatlah;

import static catatlah.TestRunner.check;
import static catatlah.TestRunner.contains;
import static catatlah.TestRunner.eq;
import static catatlah.TestRunner.suite;
import static catatlah.TestRunner.test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/** The .txt database, the audit chain, usage counts and passwords. */
final class StorageTests {

    private static final LocalDate TODAY = CoreTests.TODAY;

    private StorageTests() {
    }

    /** The timestamped .bad-backup copies of one table, oldest first. */
    static Path[] backups(Path dir, String name) throws IOException {
        Path[] found = new Path[8];
        int count = 0;
        try (java.nio.file.DirectoryStream<Path> stream =
                     Files.newDirectoryStream(dir, name + ".bad-backup*")) {
            for (Path p : stream) {
                if (count == found.length) {
                    Path[] bigger = new Path[found.length * 2];
                    for (int i = 0; i < count; i++) {
                        bigger[i] = found[i];
                    }
                    found = bigger;
                }
                found[count++] = p;
            }
        }
        Path[] out = new Path[count];
        for (int i = 0; i < count; i++) {
            out[i] = found[i];
        }
        for (int i = 1; i < out.length; i++) {
            Path key = out[i];
            int j = i - 1;
            while (j >= 0 && out[j].getFileName().toString().compareTo(key.getFileName().toString()) > 0) {
                out[j + 1] = out[j];
                j--;
            }
            out[j + 1] = key;
        }
        return out;
    }

    static void run() {
        suite("DataStore (.txt files)");
        test("everything survives save and load, including | and \\ in text", () -> {
            Path dir = TestRunner.tempDir("store");
            try {
                DataStore store = new DataStore(dir);
                UserRegistry users = new UserRegistry();
                users.add(new User("aina", "pbkdf2$1$aa$bb", TODAY));
                users.add(new User("ben_2", "pbkdf2$1$cc$dd", TODAY.minusDays(3)));
                Ledger ledger = new Ledger();
                ledger.add(new ExpenseRecord("E00001", "aina", 1250, TODAY, "Nasi | lemak \\ special", "Food", "manual"));
                ledger.add(new IncomeRecord("E00002", "aina", 80000, TODAY, "Allowance", "Mum", "manual"));
                ProfileBook profiles = new ProfileBook();
                Profile p = profiles.forUser("aina");
                p.setCashOnHandSen(48750);
                p.setPaydayDay(25);
                p.setGoalTitle("Laptop");
                p.setGoalTargetSen(300000);
                p.setGoalDeadline(TODAY.plusMonths(3));
                InstalmentBook inst = new InstalmentBook();
                inst.add(new Instalment(inst.newId(), "aina", "Shopee PayLater", 6000, TODAY.plusDays(4), false));
                ReceivableBook rec = new ReceivableBook();
                Receivable r = new Receivable(rec.newId(), "aina", "Ali", 3000, "Dinner", TODAY.plusDays(7));
                r.recordReminder(TODAY);
                rec.add(r);
                UsageLimiter usage = new UsageLimiter();
                usage.set("aina", TODAY, 7);
                store.saveAll(users, ledger, profiles, inst, rec, usage);

                String entries = Files.readString(dir.resolve(DataStore.ENTRIES), StandardCharsets.UTF_8);
                check(entries.startsWith("# CATATLAH entries v1"), "header line");
                contains(entries, "Nasi \\p lemak \\\\ special", "escaped pipe and backslash");
                check(!Files.exists(dir.resolve(DataStore.ENTRIES + ".tmp")), "temp file moved away");

                DataStore again = new DataStore(dir);
                UserRegistry u2 = new UserRegistry();
                Ledger l2 = new Ledger();
                ProfileBook p2 = new ProfileBook();
                InstalmentBook i2 = new InstalmentBook();
                ReceivableBook r2 = new ReceivableBook();
                UsageLimiter g2 = new UsageLimiter();
                again.loadAll(u2, l2, p2, i2, r2, g2);
                eq(0, again.getWarnings().length, "no warnings");
                eq(2, u2.size(), "users");
                eq("pbkdf2$1$aa$bb", u2.find("aina").getPasswordHash(), "password hash");
                eq(TODAY.minusDays(3), u2.find("ben_2").getCreated(), "created date");
                String usersTxt = Files.readString(dir.resolve(DataStore.USERS), StandardCharsets.UTF_8);
                contains(usersTxt, "# CATATLAH users v4: username|passwordHash|created|totpSecret|totpOn|recoveryHashes", "users header");
                contains(usersTxt, "aina|pbkdf2$1$aa$bb|" + TODAY, "users row is username|hash|created");
                eq("Nasi | lemak \\ special", l2.findById("E00001").getDescription(), "description");
                eq("Mum", l2.findById("E00002").extraField(), "income from");
                Profile back = p2.find("aina");
                eq(48750L, back.getCashOnHandSen(), "cash");
                eq(25, back.getPaydayDay(), "payday");
                eq(TODAY.plusMonths(3), back.getGoalDeadline(), "deadline");
                eq(1, i2.size(), "instalments");
                eq("B0002", i2.newId(), "instalment ids continue");
                eq(1, r2.get(0).remindersThisWeek(TODAY), "reminder dates");
                eq(7, g2.used("aina", TODAY), "usage");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("a damaged line is skipped, reported and backed up", () -> {
            Path dir = TestRunner.tempDir("damaged");
            try {
                Files.writeString(dir.resolve(DataStore.ENTRIES), "# header\n"
                        + "E00001|aina|EXPENSE|1250|Food|Lunch|2026-11-20|manual\n"
                        + "E00002|aina|EXPENSE|notanumber|Food|Bad|2026-11-20|manual\n"
                        + "E00003|aina|EXPENSE|500|Food|Kopi|2026-11-20|manual\n", StandardCharsets.UTF_8);
                DataStore store = new DataStore(dir);
                Ledger l = new Ledger();
                store.loadAll(new UserRegistry(), l, new ProfileBook(), new InstalmentBook(), new ReceivableBook(),
                        new UsageLimiter());
                eq(2, l.size(), "good lines kept");
                eq(1, store.getWarnings().length, "one warning");
                contains(store.getWarnings()[0], "E00002", "names the line");
                check(backups(dir, DataStore.ENTRIES).length == 1, "one timestamped backup kept");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("missing files mean an empty book", () -> {
            Path dir = TestRunner.tempDir("empty");
            try {
                DataStore store = new DataStore(dir.resolve("new"));
                Ledger l = new Ledger();
                store.loadAll(new UserRegistry(), l, new ProfileBook(), new InstalmentBook(), new ReceivableBook(),
                        new UsageLimiter());
                eq(0, l.size(), "empty");
                check(Files.isDirectory(dir.resolve("new").resolve("reports")), "reports folder made");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });

        suite("AuditLog (hash chain)");
        test("a clean chain verifies", () -> {
            Path dir = TestRunner.tempDir("audit");
            try {
                AuditLog log = new AuditLog(dir.resolve("audit.txt"));
                log.record("aina", "ADD", "E00001 EXPENSE 1250");
                log.record("aina", "DELETE", "E00001");
                log.record("aina", "PASSWORD_CHANGED", "");
                contains(log.verify(), "OK: 3 entries", "verify");
                AuditLog reopened = new AuditLog(dir.resolve("audit.txt"));
                eq(3L, reopened.getLastSeq(), "continues after reopening");
                reopened.record("aina", "LOGOUT", "");
                contains(reopened.verify(), "OK: 4 entries", "still intact");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("an edited line breaks the chain", () -> {
            Path dir = TestRunner.tempDir("audit-edit");
            try {
                Path file = dir.resolve("audit.txt");
                AuditLog log = new AuditLog(file);
                log.record("aina", "ADD", "E00001 EXPENSE 1250");
                log.record("aina", "ADD", "E00002 EXPENSE 900");
                String text = Files.readString(file, StandardCharsets.UTF_8);
                Files.writeString(file, text.replace("EXPENSE 1250", "EXPENSE 125"), StandardCharsets.UTF_8);
                contains(new AuditLog(file).verify(), "BROKEN at line 2", "edit found");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });
        test("a removed line breaks the chain", () -> {
            Path dir = TestRunner.tempDir("audit-cut");
            try {
                Path file = dir.resolve("audit.txt");
                AuditLog log = new AuditLog(file);
                log.record("aina", "ADD", "one");
                log.record("aina", "ADD", "two");
                log.record("aina", "ADD", "three");
                String[] lines = Files.readString(file, StandardCharsets.UTF_8).split("\n");
                Files.writeString(file, lines[0] + "\n" + lines[1] + "\n" + lines[3] + "\n", StandardCharsets.UTF_8);
                contains(new AuditLog(file).verify(), "BROKEN", "removal found");
            } finally {
                TestRunner.deleteTree(dir);
            }
        });

        test("profile rows from before the tour column still load", () -> {
            Profile old = Profile.fromFields("aina|78110|25|80000||0|0||0|21".split("\\|", -1));
            check(!old.isTourDone(), "missing column means the tour was not seen");
            eq(21, old.getAge(), "other fields intact");
            old.setTourDone(true);
            eq("true", old.toFields()[10], "new column written");
            check(Profile.fromFields(old.toFields()).isTourDone(), "round trip");
        });

        suite("UsageLimiter (daily AI allowance)");
        test("20 a day, reset at a new day", () -> {
            UsageLimiter u = new UsageLimiter();
            User s = new User("aina", "x", TODAY);
            eq(20, u.dailyLimit(s), "daily limit");
            for (int i = 0; i < 20; i++) {
                check(u.tryUse(s, TODAY), "use " + i);
            }
            check(!u.tryUse(s, TODAY), "21st refused");
            eq(20, u.remaining(s, TODAY.plusDays(1)), "new day");
            u.reset("aina", TODAY);
            eq(0, u.used("aina", TODAY), "reset");
        });

        suite("PasswordHasher");
        test("hash, match and refuse", () -> {
            String h = PasswordHasher.hash("Pass1234".toCharArray());
            check(h.startsWith("pbkdf2$120000$"), "format");
            check(!h.contains("Pass1234"), "no plain text");
            check(PasswordHasher.matches("Pass1234".toCharArray(), h), "right password");
            check(!PasswordHasher.matches("Pass12345".toCharArray(), h), "wrong password");
            check(!h.equals(PasswordHasher.hash("Pass1234".toCharArray())), "salted");
            check(!PasswordHasher.matches("x".toCharArray(), "plain"), "bad stored value");
            check(!PasswordHasher.matches("x".toCharArray(), "pbkdf2$1$00$00"), "too few iterations refused");
        });
        test("passwords need 8+ characters", () -> {
            check(PasswordHasher.weakness("short1".toCharArray()) != null, "short");
            check(PasswordHasher.weakness("12345678".toCharArray()) == null, "8 digits is fine (test account)");
            check(PasswordHasher.weakness("Pass1234".toCharArray()) == null, "good");
            check(PasswordHasher.weakness("x".repeat(129).toCharArray()) != null, "too long");
        });
    }
}
