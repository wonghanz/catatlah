package catatlah;

import java.time.LocalDate;

/** One buy-now-pay-later instalment (for example Shopee PayLater RM60 due 24 Nov). */
public class Instalment {

    private final String id;
    private final String username;
    private final String provider;
    private final long amountSen;
    private final LocalDate due;
    private boolean paid;

    public Instalment(String id, String username, String provider, long amountSen, LocalDate due, boolean paid) {
        if (amountSen <= 0 || amountSen > MoneyUtil.MAX_SEN) {
            throw new IllegalArgumentException("Instalment amount is out of range");
        }
        this.id = id;
        this.username = username;
        this.provider = provider == null || provider.isBlank() ? "BNPL" : provider;
        this.amountSen = amountSen;
        this.due = due;
        this.paid = paid;
    }

    public String getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getProvider() {
        return provider;
    }

    public long getAmountSen() {
        return amountSen;
    }

    public LocalDate getDue() {
        return due;
    }

    public boolean isPaid() {
        return paid;
    }

    public void markPaid() {
        paid = true;
    }

    /** Unpaid and already past its due date. */
    public boolean isLate(LocalDate today) {
        return !paid && due.isBefore(today);
    }

    /** instalments.txt: id|username|provider|amountSen|due|paid */
    public String[] toFields() {
        return new String[]{id, username, provider, Long.toString(amountSen), due.toString(), Boolean.toString(paid)};
    }

    public static Instalment fromFields(String[] f) {
        return new Instalment(f[0], f[1], f[2], Long.parseLong(f[3]), LocalDate.parse(f[4]),
                Boolean.parseBoolean(f[5]));
    }
}
