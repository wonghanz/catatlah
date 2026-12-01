package catatlah;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;

/**
 * All ledger lines, kept in a plain array with a separate counter.
 * Searching, adding and deleting are done with loops, as the course requires.
 */
public class Ledger {

    // Entries share a date across income and expense types. Their issued numbers preserve creation order
    // even after a deleted entry is restored; imported IDs without a number have a stable text order.
    private static final Comparator<LedgerRecord> NEWEST_FIRST = Comparator.comparing(LedgerRecord::getDate)
            .thenComparingLong(record -> entryNumber(record.getId())).thenComparing(LedgerRecord::getId).reversed();
    private LedgerRecord[] records = new LedgerRecord[16];
    private int recordCount = 0;
    private long nextNumber = 1;

    public int size() {
        return recordCount;
    }

    public LedgerRecord get(int index) {
        if (index < 0 || index >= recordCount) {
            throw new IndexOutOfBoundsException("No record at " + index);
        }
        return records[index];
    }

    /** Issues the next id such as "E00042". */
    public String newId() {
        String number = Long.toString(nextNumber++);
        StringBuilder sb = new StringBuilder("E");
        for (int i = number.length(); i < 5; i++) {
            sb.append('0');
        }
        return sb.append(number).toString();
    }

    public void add(LedgerRecord record) {
        if (findById(record.getId()) != null) {
            throw new IllegalArgumentException("Duplicate entry id " + record.getId());
        }
        if (recordCount == records.length) {
            LedgerRecord[] bigger = new LedgerRecord[records.length * 2];
            for (int i = 0; i < recordCount; i++) {
                bigger[i] = records[i];
            }
            records = bigger;
        }
        records[recordCount++] = record;
        // keep ids unique after loading from file
        long number = entryNumber(record.getId());
        if (number >= nextNumber) {
            nextNumber = number + 1;
        }
    }

    private static long entryNumber(String id) {
        if (id.length() < 2 || (id.charAt(0) != 'E' && id.charAt(0) != 'e')) return -1;
        try {
            return Long.parseLong(id, 1, id.length(), 10);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    public LedgerRecord findById(String id) {
        for (int i = 0; i < recordCount; i++) {
            if (records[i].getId().equalsIgnoreCase(id)) {
                return records[i];
            }
        }
        return null;
    }

    /** Finds a record that belongs to this user (other users' records are never returned). */
    public LedgerRecord findForUser(String username, String id) {
        LedgerRecord r = findById(id);
        return r != null && r.getUsername().equals(username) ? r : null;
    }

    /** Removes the record and closes the gap. Returns the removed record, or null. */
    public LedgerRecord delete(String username, String id) {
        for (int i = 0; i < recordCount; i++) {
            if (records[i].getId().equalsIgnoreCase(id) && records[i].getUsername().equals(username)) {
                LedgerRecord removed = records[i];
                for (int j = i; j < recordCount - 1; j++) {
                    records[j] = records[j + 1];
                }
                records[--recordCount] = null;
                return removed;
            }
        }
        return null;
    }

    /** Replaces a record with the same id (used by undo of an edit). */
    public boolean replace(LedgerRecord record) {
        for (int i = 0; i < recordCount; i++) {
            if (records[i].getId().equals(record.getId())) {
                records[i] = record;
                return true;
            }
        }
        return false;
    }

    /**
     * Records of one user, newest first, optionally filtered by a keyword (description, category or
     * id), an exact category and a date range. Bounds may be null; an empty category matches all.
     */
    public LedgerRecord[] search(String username, String keyword, String category, LocalDate from, LocalDate to) {
        String needle = keyword == null ? "" : keyword.trim().toLowerCase();
        int matches = 0;
        for (int i = 0; i < recordCount; i++) {
            if (matches(records[i], username, needle, category, from, to)) {
                matches++;
            }
        }
        LedgerRecord[] out = new LedgerRecord[matches];
        int k = 0;
        for (int i = 0; i < recordCount; i++) {
            if (matches(records[i], username, needle, category, from, to)) {
                out[k++] = records[i];
            }
        }
        Arrays.sort(out, NEWEST_FIRST);
        return out;
    }

    private static boolean matches(LedgerRecord r, String username, String needle, String category,
                                   LocalDate from, LocalDate to) {
        if (!r.getUsername().equals(username)) {
            return false;
        }
        if (from != null && r.getDate().isBefore(from)) {
            return false;
        }
        if (to != null && r.getDate().isAfter(to)) {
            return false;
        }
        // Income has no category, so an exact category filter only ever matches expenses.
        if (category != null && !category.isEmpty()
                && !(r instanceof ExpenseRecord && ((ExpenseRecord) r).getCategory().equals(category))) {
            return false;
        }
        if (needle.isEmpty()) {
            return true;
        }
        String hay = (r.getDescription() + " " + r.extraField()).toLowerCase();
        return r.getId().equalsIgnoreCase(needle) || hay.contains(needle);
    }

    /** Total spending (money out) between two dates, inclusive. */
    public long spent(String username, LocalDate from, LocalDate to) {
        long total = 0;
        for (int i = 0; i < recordCount; i++) {
            LedgerRecord r = records[i];
            if (r.getUsername().equals(username) && r.isSpending() && !r.getDate().isBefore(from)
                    && !r.getDate().isAfter(to)) {
                total += r.getAmountSen();
            }
        }
        return total;
    }

    /** Total money in between two dates, inclusive. */
    public long received(String username, LocalDate from, LocalDate to) {
        long total = 0;
        for (int i = 0; i < recordCount; i++) {
            LedgerRecord r = records[i];
            if (r.getUsername().equals(username) && !r.isSpending() && !r.getDate().isBefore(from)
                    && !r.getDate().isAfter(to)) {
                total += r.getAmountSen();
            }
        }
        return total;
    }

    /** True when the same user already has a line with this description, amount and date. */
    public boolean looksDuplicate(String username, long amountSen, String description, LocalDate date) {
        for (int i = 0; i < recordCount; i++) {
            LedgerRecord r = records[i];
            if (r.getUsername().equals(username) && r.getAmountSen() == amountSen && r.getDate().equals(date)
                    && r.getDescription().equalsIgnoreCase(description.trim())) {
                return true;
            }
        }
        return false;
    }
}
