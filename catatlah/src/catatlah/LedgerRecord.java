package catatlah;

import java.time.LocalDate;

/**
 * Abstract parent of every ledger line. Subclasses decide the sign of the amount,
 * how the line is described and what extra field they store.
 */
public abstract class LedgerRecord {

    private final String id;
    private final String username;
    private long amountSen;
    private LocalDate date;
    private String description;
    private final String source;

    protected LedgerRecord(String id, String username, long amountSen, LocalDate date, String description,
                           String source) {
        if (amountSen <= 0 || amountSen > MoneyUtil.MAX_SEN) {
            throw new IllegalArgumentException("Amount must be between RM0.01 and RM10,000,000.00");
        }
        this.id = id;
        this.username = username;
        this.amountSen = amountSen;
        this.date = date;
        this.description = description == null || description.isBlank() ? "Entry" : description;
        this.source = source == null ? "manual" : source;
    }

    /** "EXPENSE" or "INCOME": the type written to entries.txt. */
    public abstract String typeCode();

    /** Money out is negative, money in is positive. */
    public abstract long signedAmount();

    /** True when this line counts as spending. */
    public abstract boolean isSpending();

    /** The subclass-specific field (category for an expense, source of money for an income). */
    public abstract String extraField();

    /** One readable line for the ledger page. */
    public abstract String describe();

    /** A copy with the same id, used to put a line back exactly as it was (undo). */
    public abstract LedgerRecord copy();

    public String getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public long getAmountSen() {
        return amountSen;
    }

    public void setAmountSen(long amountSen) {
        if (amountSen <= 0 || amountSen > MoneyUtil.MAX_SEN) {
            throw new IllegalArgumentException("Amount must be between RM0.01 and RM10,000,000.00");
        }
        this.amountSen = amountSen;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description == null || description.isBlank() ? "Entry" : description;
    }

    public String getSource() {
        return source;
    }

    /** The receipt photo kept with expense entries, or null for every other line. */
    public String getReceiptPhoto() {
        return null;
    }

    /**
     * Fields in entries.txt order: id|username|type|amountSen|extra|description|date|source.
     * A receipt expense adds one more field at the end: the base64 JPEG photo.
     */
    public String[] toFields() {
        String[] plain = {id, username, typeCode(), Long.toString(amountSen), extraField(), description,
                date.toString(), source};
        String photo = getReceiptPhoto();
        if (photo == null || photo.isEmpty()) {
            return plain;
        }
        String[] withPhoto = new String[plain.length + 1];
        System.arraycopy(plain, 0, withPhoto, 0, plain.length);
        withPhoto[plain.length] = photo;
        return withPhoto;
    }

    /** Builds the right subclass from one line of entries.txt. */
    public static LedgerRecord fromFields(String[] f) {
        if (f.length < 8) {
            throw new IllegalArgumentException("Entry line has " + f.length + " fields, expected 8 or 9");
        }
        long amount = Long.parseLong(f[3]);
        LocalDate date = LocalDate.parse(f[6]);
        String photo = f.length > 8 ? f[8] : "";
        if (f[2].equals("INCOME")) {
            return new IncomeRecord(f[0], f[1], amount, date, f[5], f[4], f[7]);
        }
        if (f[2].equals("EXPENSE")) {
            return new ExpenseRecord(f[0], f[1], amount, date, f[5], f[4], f[7], photo);
        }
        throw new IllegalArgumentException("Unknown entry type " + f[2]);
    }
}
