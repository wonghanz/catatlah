package catatlah.ledger;

import catatlah.core.Json;
import catatlah.core.Money;
import catatlah.storage.EventLog;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The ledger: a projection of the event log. Every change returns an undo plan,
 * and undoing is itself an event, so history stays append-only.
 */
public final class LedgerBook {

    /** How to reverse one change. */
    public record UndoPlan(String kind, Entry before, Entry after) {
        public static final String REMOVE = "remove";   // undo an add
        public static final String RESTORE = "restore"; // undo a delete
        public static final String REVERT = "revert";   // undo an edit
    }

    private final EventLog log;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final AtomicLong receiptCounter = new AtomicLong();

    public LedgerBook(EventLog log) {
        this.log = log;
        replay();
    }

    @SuppressWarnings("unchecked")
    private void replay() {
        for (EventLog.Event e : log.all()) {
            Map<String, Object> data = e.data();
            switch (e.type()) {
                case "entry.added", "entry.restored", "entry.edited" -> {
                    Entry entry = Entry.fromMap(e.userId(), (Map<String, Object>) data.get("entry"));
                    entries.put(entry.id(), entry);
                }
                case "entry.deleted" -> entries.remove(Json.str(data, "id"));
                default -> { }
            }
        }
    }

    public synchronized String newReceiptNumber(String prefix) {
        return prefix + (System.currentTimeMillis() / 1000) + receiptCounter.incrementAndGet();
    }

    public synchronized UndoPlan add(Entry entry, String actor) {
        if (entries.containsKey(entry.id())) {
            throw new IllegalArgumentException("Entry already exists: " + entry.id());
        }
        Entry withReceipt = entry.tranNo() == null
                ? new Entry(entry.id(), entry.userId(), entry.ledger(), newReceiptNumber("TXN"), entry.amount(),
                entry.direction(), entry.category(), entry.description(), entry.rawDescription(), entry.date(),
                entry.source(), entry.balanceBroughtForward())
                : entry;
        log.append("entry.added", withReceipt.userId(), actor, Json.map("entry", withReceipt.toMap()));
        entries.put(withReceipt.id(), withReceipt);
        return new UndoPlan(UndoPlan.REMOVE, null, withReceipt);
    }

    /** Creates a new entry from parts (used by capture, receipts and splits). */
    public Entry newEntry(String userId, String ledger, Money amount, Entry.Direction direction, String category,
                          String description, LocalDate date, String source) {
        String clean = description == null ? "Entry" : description;
        return new Entry("e_" + UUID.randomUUID(), userId, ledger, null, amount, direction, category, clean,
                TagCodec.encode(amount.currency(), category, clean), date, source, false);
    }

    public synchronized UndoPlan edit(String userId, String id, Money newAmount, String newDescription,
                                      String newCategory, String actor) {
        Entry before = require(userId, id);
        Entry after = before.withAmountAndDescription(
                newAmount == null ? before.amount() : newAmount, newDescription, newCategory);
        log.append("entry.edited", userId, actor, Json.map("entry", after.toMap(), "before", before.toMap()));
        entries.put(id, after);
        return new UndoPlan(UndoPlan.REVERT, before, after);
    }

    public synchronized UndoPlan delete(String userId, String id, String actor) {
        Entry before = require(userId, id);
        log.append("entry.deleted", userId, actor, Json.map("id", id, "before", before.toMap()));
        entries.remove(id);
        return new UndoPlan(UndoPlan.RESTORE, before, null);
    }

    /** Applies the inverse of a plan. Returns false when the ledger has moved on and it cannot apply cleanly. */
    public synchronized boolean undo(UndoPlan plan, String actor) {
        switch (plan.kind()) {
            case UndoPlan.REMOVE -> {
                Entry current = entries.get(plan.after().id());
                if (current == null) {
                    return false;
                }
                log.append("entry.deleted", current.userId(), actor, Json.map("id", current.id(), "undo", true));
                entries.remove(current.id());
                return true;
            }
            case UndoPlan.RESTORE -> {
                if (entries.containsKey(plan.before().id())) {
                    return false;
                }
                log.append("entry.restored", plan.before().userId(), actor, Json.map("entry", plan.before().toMap()));
                entries.put(plan.before().id(), plan.before());
                return true;
            }
            case UndoPlan.REVERT -> {
                Entry current = entries.get(plan.before().id());
                if (current == null || !current.equals(plan.after())) {
                    return false;
                }
                log.append("entry.edited", plan.before().userId(), actor,
                        Json.map("entry", plan.before().toMap(), "undo", true));
                entries.put(plan.before().id(), plan.before());
                return true;
            }
            default -> throw new IllegalArgumentException("Unknown undo kind " + plan.kind());
        }
    }

    public synchronized Optional<Entry> find(String userId, String id) {
        Entry e = entries.get(id);
        return e != null && e.userId().equals(userId) ? Optional.of(e) : Optional.empty();
    }

    private Entry require(String userId, String id) {
        return find(userId, id).orElseThrow(() -> new IllegalArgumentException("No such entry"));
    }

    public synchronized List<Entry> list(String userId) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries.values()) {
            if (e.userId().equals(userId)) {
                out.add(e);
            }
        }
        out.sort(Comparator.comparing(Entry::date).reversed().thenComparing(Entry::id));
        return out;
    }

    /** Search by text (description or category), date range and amount range, newest first. */
    public synchronized List<Entry> query(String userId, String text, LocalDate from, LocalDate to,
                                          Money min, Money max, int limit) {
        String needle = text == null ? null : text.toLowerCase(Locale.ROOT).trim();
        List<Entry> out = new ArrayList<>();
        for (Entry e : list(userId)) {
            if (needle != null && !needle.isEmpty()) {
                String hay = (e.description() + " " + (e.category() == null ? "" : e.category()))
                        .toLowerCase(Locale.ROOT);
                if (!hay.contains(needle)) {
                    continue;
                }
            }
            if (from != null && e.date().isBefore(from)) {
                continue;
            }
            if (to != null && e.date().isAfter(to)) {
                continue;
            }
            if (min != null && e.amount().lessThan(min)) {
                continue;
            }
            if (max != null && e.amount().greaterThan(max)) {
                continue;
            }
            out.add(e);
            if (out.size() >= Math.max(1, limit)) {
                break;
            }
        }
        return out;
    }

    /** Spending (money out, excluding opening balances) between two dates, inclusive. */
    public synchronized Money spent(String userId, LocalDate from, LocalDate to, String currency) {
        Money total = Money.zero(currency);
        for (Entry e : list(userId)) {
            if (e.isSpending() && e.amount().currency().equals(currency)
                    && !e.date().isBefore(from) && !e.date().isAfter(to)) {
                total = total.plus(e.amount());
            }
        }
        return total;
    }

    public synchronized Money received(String userId, LocalDate from, LocalDate to, String currency) {
        Money total = Money.zero(currency);
        for (Entry e : list(userId)) {
            if (e.direction() == Entry.Direction.IN && !e.balanceBroughtForward()
                    && e.amount().currency().equals(currency)
                    && !e.date().isBefore(from) && !e.date().isAfter(to)) {
                total = total.plus(e.amount());
            }
        }
        return total;
    }

    /** Same description, amount and date as an existing row: likely a duplicate. */
    public synchronized boolean looksDuplicate(String userId, Money amount, String description, LocalDate date) {
        for (Entry e : list(userId)) {
            if (e.amount().equals(amount) && e.date().equals(date)
                    && e.description().equalsIgnoreCase(description == null ? "" : description.trim())) {
                return true;
            }
        }
        return false;
    }

    /** Mirrors api2 rows into the book; a re-read of the same row updates it instead of duplicating it. */
    public synchronized int mirror(List<Entry> api2Rows) {
        int changed = 0;
        for (Entry row : api2Rows) {
            Entry existing = entries.get(row.id());
            if (row.equals(existing)) {
                continue;
            }
            log.append(existing == null ? "entry.added" : "entry.edited", row.userId(), "sync:api2",
                    Json.map("entry", row.toMap()));
            entries.put(row.id(), row);
            changed++;
        }
        return changed;
    }
}
