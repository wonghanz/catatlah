package catatlah.test;

import catatlah.core.Money;
import catatlah.ledger.Api2Replies;
import catatlah.ledger.Entry;
import catatlah.ledger.LedgerBook;
import catatlah.ledger.TagCodec;
import catatlah.storage.EventLog;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static catatlah.test.Check.*;

public class LedgerTest {

    static final LocalDate D = LocalDate.of(2026, 11, 20);

    // ---------------------------------------------------------------- tags

    public void testTagsSplitAndRebuild() {
        TagCodec.Tagged t = TagCodec.decode("[MYR] [Category: Dining] Lunch chicken rice");
        eq("MYR", t.currency());
        eq("Dining", t.category());
        eq("Lunch chicken rice", t.text());
        eq("[USD] [Category: Travel] Hotel", TagCodec.encode("USD", "Travel", "Hotel"));
        eq("Plain text", TagCodec.decode("Plain text").text());
        eq("Entry", TagCodec.decode("[MYR]").text());
        eq("[MYR] Note (x)", TagCodec.encode("MYR", null, "Note [x]"));
    }

    // ---------------------------------------------------------------- api2 replies

    public void testLedgerListReply() {
        Api2Replies.LedgerList l = Api2Replies.parseLedgers(
                "{\"status\":\"200\",\"message\":\"ok\",\"data\":[{\"ledger_name\":\"Expenses\",\"description\":\"Daily\","
                        + "\"amount\":\"120.50\",\"initial_balance\":0},{\"ledger_name\":\"\"}]}");
        isTrue(l.status().ok(), "status 200 is ok");
        eq(1, l.ledgers().size());
        eq("Expenses", l.ledgers().get(0).name());
        eq(1, l.errors().size());
    }

    public void testStatusOtherThan200IsAFailureEvenWithHttp200() {
        Api2Replies.Status s = Api2Replies.parseStatus("{\"status\":\"error\",\"message\":\"Ledger locked\"}");
        isFalse(s.ok(), "error status is not ok");
        eq("Ledger locked", s.message());
        isFalse(Api2Replies.parseStatus("").ok(), "empty body is not ok");
    }

    public void testTransactionReplyHandlesMixedTypesAndOpeningRows() {
        String body = "{\"status\":\"200\",\"message\":\"ok\",\"data\":["
                + "{\"id\":101,\"amount\":\"18.00\",\"description\":\"[MYR] [Category: Food] Lunch\",\"tdate\":\"12/11/2026\",\"tran_no\":\"TXN1\"},"
                + "{\"id\":\"102\",\"amount\":7.5,\"description\":\"Kopi\",\"time\":\"Thursday, November 12, 2026 8:27:22 PM\"},"
                + "{\"id\":\"1\",\"amount\":\"500.00\",\"description\":\"Opening\",\"tdate\":\"01/11/2026\",\"details\":\"Balance b/f\"},"
                + "{\"id\":\"103\",\"description\":\"No amount\",\"tdate\":\"12/11/2026\"},"
                + "{\"id\":\"104\",\"amount\":\"9.00\",\"description\":\"Bad date\",\"tdate\":\"31/02/2026\"}"
                + "]}";
        Api2Replies.TransactionList t = Api2Replies.parseTransactions(body, "Expenses", "u1");
        isTrue(t.status().ok(), "ok");
        eq(3, t.entries().size());
        eq(2, t.errors().size());
        Entry lunch = t.entries().get(0);
        eq("api2:Expenses:101", lunch.id());
        eq(Money.myr("18.00"), lunch.amount());
        eq("Food", lunch.category());
        eq("Lunch", lunch.description());
        eq(LocalDate.of(2026, 11, 12), lunch.date());
        eq(Entry.Direction.OUT, lunch.direction());
        eq(LocalDate.of(2026, 11, 12), t.entries().get(1).date());
        isTrue(t.entries().get(2).balanceBroughtForward(), "opening row flagged");
        isFalse(t.entries().get(2).isSpending(), "opening row is not spending");
    }

    public void testConcatenatedTransactionRepliesAreMerged() {
        String body = "{\"status\":\"200\",\"message\":\"ok\",\"data\":[{\"id\":1,\"amount\":\"1.00\",\"description\":\"A\","
                + "\"tdate\":\"01/11/2026\"}]}{\"status\":\"200\",\"data\":[{\"id\":2,\"amount\":\"2.00\",\"description\":\"B\","
                + "\"tdate\":\"02/11/2026\"}]}";
        eq(2, Api2Replies.parseTransactions(body, "Income", "u").entries().size());
        eq(Entry.Direction.IN, Api2Replies.parseTransactions(body, "Income", "u").entries().get(0).direction());
    }

    // ---------------------------------------------------------------- book

    private static LedgerBook book() {
        return new LedgerBook(new EventLog(EventLogTest.CLOCK));
    }

    private static Entry entry(LedgerBook b, String user, String desc, String amount, LocalDate date) {
        return b.newEntry(user, "Expenses", Money.myr(amount), Entry.Direction.OUT, "Food", desc, date, "manual");
    }

    public void testAddEditDeleteAndUndo() {
        LedgerBook b = book();
        LedgerBook.UndoPlan add = b.add(entry(b, "u1", "Lunch", "18.00", D), "t");
        String id = add.after().id();
        notNull(add.after().tranNo(), "receipt number assigned");
        eq(1, b.list("u1").size());

        LedgerBook.UndoPlan edit = b.edit("u1", id, Money.myr("20.00"), null, null, "t");
        eq(Money.myr("20.00"), b.find("u1", id).orElseThrow().amount());
        isTrue(b.undo(edit, "t"), "edit undone");
        eq(Money.myr("18.00"), b.find("u1", id).orElseThrow().amount());

        LedgerBook.UndoPlan del = b.delete("u1", id, "t");
        eq(0, b.list("u1").size());
        isTrue(b.undo(del, "t"), "delete undone");
        eq(1, b.list("u1").size());
        isFalse(b.undo(del, "t"), "the same restore cannot run twice");

        isTrue(b.undo(add, "t"), "add undone");
        eq(0, b.list("u1").size());
    }

    public void testUndoRefusesWhenTheRowChangedSince() {
        LedgerBook b = book();
        String id = b.add(entry(b, "u1", "Lunch", "18.00", D), "t").after().id();
        LedgerBook.UndoPlan first = b.edit("u1", id, Money.myr("20.00"), null, null, "t");
        b.edit("u1", id, Money.myr("25.00"), null, null, "t");
        isFalse(b.undo(first, "t"), "stale undo refused");
        eq(Money.myr("25.00"), b.find("u1", id).orElseThrow().amount());
    }

    public void testUsersCannotSeeOrChangeEachOthersRows() {
        LedgerBook b = book();
        String id = b.add(entry(b, "u1", "Lunch", "18.00", D), "t").after().id();
        isTrue(b.find("u2", id).isEmpty(), "u2 cannot see u1's row");
        fails(IllegalArgumentException.class, () -> b.delete("u2", id, "t"));
        eq(0, b.list("u2").size());
    }

    public void testSpentExcludesIncomeAndOpeningBalances() {
        LedgerBook b = book();
        b.add(entry(b, "u", "Lunch", "18.00", D), "t");
        b.add(b.newEntry("u", "Income", Money.myr("800"), Entry.Direction.IN, "Income", "Allowance", D, "manual"), "t");
        b.add(new Entry("api2:Expenses:1", "u", "Expenses", "T1", Money.myr("500"), Entry.Direction.OUT, null,
                "Opening", "Opening", D, "api2", true), "t");
        eq(Money.myr("18.00"), b.spent("u", D, D, "MYR"));
        eq(Money.myr("800.00"), b.received("u", D, D, "MYR"));
    }

    public void testQueryAndDuplicateCheck() {
        LedgerBook b = book();
        b.add(entry(b, "u", "Kopi O", "3.20", D), "t");
        b.add(entry(b, "u", "Nasi lemak", "8.50", D.minusDays(3)), "t");
        eq(1, b.query("u", "kopi", null, null, null, null, 10).size());
        eq(1, b.query("u", null, D.minusDays(1), null, null, null, 10).size());
        eq(1, b.query("u", null, null, null, Money.myr("5"), null, 10).size());
        isTrue(b.looksDuplicate("u", Money.myr("3.20"), "kopi o", D), "same row is a duplicate");
        isFalse(b.looksDuplicate("u", Money.myr("3.20"), "kopi o", D.minusDays(1)), "other day is not");
    }

    public void testMirrorIsIdempotent() {
        LedgerBook b = book();
        List<Entry> rows = Api2Replies.parseTransactions(
                "{\"status\":\"200\",\"data\":[{\"id\":1,\"amount\":\"1.00\",\"description\":\"A\",\"tdate\":\"01/11/2026\"}]}",
                "Expenses", "u").entries();
        eq(1, b.mirror(rows));
        eq(0, b.mirror(rows));
        eq(1, b.list("u").size());
    }

    public void testStateIsRebuiltFromTheLog() throws Exception {
        Path file = Files.createTempDirectory("catatlah-book").resolve("events.log");
        EventLog log = new EventLog(file, EventLogTest.CLOCK);
        LedgerBook b = new LedgerBook(log);
        String id = b.add(entry(b, "u", "Lunch", "18.00", D), "t").after().id();
        b.add(entry(b, "u", "Kopi", "3.00", D), "t");
        b.edit("u", id, Money.myr("19.00"), "Lunch set", null, "t");
        LedgerBook.UndoPlan del = b.delete("u", id, "t");
        b.undo(del, "t");

        LedgerBook again = new LedgerBook(new EventLog(file, EventLogTest.CLOCK));
        eq(2, again.list("u").size());
        Entry lunch = again.find("u", id).orElseThrow();
        eq(Money.myr("19.00"), lunch.amount());
        eq("Lunch set", lunch.description());
    }
}
