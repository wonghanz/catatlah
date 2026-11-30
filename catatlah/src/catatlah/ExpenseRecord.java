package catatlah;

import java.time.LocalDate;

/** Money that went out. Carries a category such as Food or Transport. */
public class ExpenseRecord extends LedgerRecord {

    private String category;
    private final String receiptPhoto;

    public ExpenseRecord(String id, String username, long amountSen, LocalDate date, String description,
                         String category, String source) {
        this(id, username, amountSen, date, description, category, source, "");
    }

    ExpenseRecord(String id, String username, long amountSen, LocalDate date, String description,
                  String category, String source, String receiptPhoto) {
        super(id, username, amountSen, date, description, source);
        this.category = category == null || category.isBlank() ? "Other" : category;
        this.receiptPhoto = receiptPhoto == null ? "" : receiptPhoto;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category == null || category.isBlank() ? "Other" : category;
    }

    @Override
    public String typeCode() {
        return "EXPENSE";
    }

    @Override
    public long signedAmount() {
        return -getAmountSen();
    }

    @Override
    public boolean isSpending() {
        return true;
    }

    @Override
    public String extraField() {
        return category;
    }

    @Override
    public String getReceiptPhoto() {
        return receiptPhoto;
    }

    @Override
    public String describe() {
        return getDate() + "  " + pad(getDescription(), 26) + pad(category, 14) + "-" + MoneyUtil.format(getAmountSen());
    }

    @Override
    public LedgerRecord copy() {
        return new ExpenseRecord(getId(), getUsername(), getAmountSen(), getDate(), getDescription(), category,
                getSource(), receiptPhoto);
    }

    static String pad(String s, int width) {
        String text = s.length() > width - 1 ? s.substring(0, width - 3) + ".." : s;
        StringBuilder sb = new StringBuilder(text);
        while (sb.length() < width) {
            sb.append(' ');
        }
        return sb.toString();
    }
}
