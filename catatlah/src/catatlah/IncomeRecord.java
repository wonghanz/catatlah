package catatlah;

import java.time.LocalDate;

/** Money that came in, such as an allowance or salary. Never counts as spending. */
public class IncomeRecord extends LedgerRecord {

    private String from;

    public IncomeRecord(String id, String username, long amountSen, LocalDate date, String description,
                        String from, String source) {
        super(id, username, amountSen, date, description, source);
        this.from = from == null || from.isBlank() ? "Income" : from;
    }

    @Override
    public String typeCode() {
        return "INCOME";
    }

    @Override
    public long signedAmount() {
        return getAmountSen();
    }

    @Override
    public boolean isSpending() {
        return false;
    }

    @Override
    public String extraField() {
        return from;
    }

    @Override
    public String describe() {
        return getDate() + "  " + ExpenseRecord.pad(getDescription(), 26) + ExpenseRecord.pad("Income", 14)
                + "+" + MoneyUtil.format(getAmountSen());
    }

    @Override
    public LedgerRecord copy() {
        return new IncomeRecord(getId(), getUsername(), getAmountSen(), getDate(), getDescription(), from,
                getSource());
    }
}
