package catatlah;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * One month of entries as a CSV file a student can open in Excel or Google Sheets.
 * Amounts are written in RM with two decimals (never in sen), expenses negative, plus three summary rows.
 * A UTF-8 BOM is written first so Excel on Windows shows Malay and Chinese text correctly.
 */
public final class CsvStatement {

    private CsvStatement() {
    }

    public static String month(Ledger ledger, String username, YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        LedgerRecord[] rows = ledger.search(username, "", from, to);
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("Date,Type,Description,Category,Amount (RM),Source,ID\r\n");
        long spent = 0;
        long received = 0;
        for (LedgerRecord record : rows) {
            boolean spending = record.isSpending();
            if (spending) {
                spent += record.getAmountSen();
            } else {
                received += record.getAmountSen();
            }
            sb.append(record.getDate()).append(',')
                    .append(spending ? "Expense" : "Income").append(',')
                    .append(field(record.getDescription())).append(',')
                    .append(field(record.extraField())).append(',')
                    .append(MoneyUtil.plain(spending ? -record.getAmountSen() : record.getAmountSen())).append(',')
                    .append(field(record.getSource())).append(',')
                    .append(record.getId()).append("\r\n");
        }
        sb.append("\r\n");
        summary(sb, "Spent", spent);
        summary(sb, "Received", received);
        summary(sb, "Net", received - spent);
        return sb.toString();
    }

    private static void summary(StringBuilder sb, String label, long sen) {
        sb.append("Summary,").append(label).append(",,,").append(MoneyUtil.plain(sen)).append(",,\r\n");
    }

    /** Quotes a value when it contains a comma, a quote or a line break, as CSV requires. */
    static String field(String value) {
        String text = value == null ? "" : value;
        boolean quote = text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\n') >= 0
                || text.indexOf('\r') >= 0;
        if (!quote) {
            return text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
