package catatlah;

import java.time.LocalDate;

/** Buy-now-pay-later instalments of every user, in a plain array with a counter. */
public class InstalmentBook {

    private Instalment[] items = new Instalment[8];
    private int itemCount = 0;
    private int nextNumber = 1;

    public int size() {
        return itemCount;
    }

    public Instalment get(int index) {
        if (index < 0 || index >= itemCount) {
            throw new IndexOutOfBoundsException("No instalment at " + index);
        }
        return items[index];
    }

    public String newId() {
        return "B" + pad4(nextNumber++);
    }

    static String pad4(int n) {
        String s = Integer.toString(n);
        while (s.length() < 4) {
            s = "0" + s;
        }
        return s;
    }

    public void add(Instalment instalment) {
        if (itemCount == items.length) {
            Instalment[] bigger = new Instalment[items.length * 2];
            for (int i = 0; i < itemCount; i++) {
                bigger[i] = items[i];
            }
            items = bigger;
        }
        items[itemCount++] = instalment;
        nextNumber = Math.max(nextNumber, numberOf(instalment.getId()) + 1);
    }

    static int numberOf(String id) {
        try {
            return Integer.parseInt(id.substring(1));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** This user's instalments, earliest due date first. */
    public Instalment[] forUser(String username) {
        int n = 0;
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getUsername().equals(username)) {
                n++;
            }
        }
        Instalment[] out = new Instalment[n];
        int k = 0;
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getUsername().equals(username)) {
                out[k++] = items[i];
            }
        }
        for (int i = 1; i < out.length; i++) {
            Instalment key = out[i];
            int j = i - 1;
            while (j >= 0 && out[j].getDue().isAfter(key.getDue())) {
                out[j + 1] = out[j];
                j--;
            }
            out[j + 1] = key;
        }
        return out;
    }

    public Instalment findForUser(String username, String id) {
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getId().equalsIgnoreCase(id) && items[i].getUsername().equals(username)) {
                return items[i];
            }
        }
        return null;
    }

    /** Unpaid instalments due on or before the date (late ones included). */
    public long unpaidDueBy(String username, LocalDate date) {
        long total = 0;
        for (int i = 0; i < itemCount; i++) {
            Instalment b = items[i];
            if (b.getUsername().equals(username) && !b.isPaid() && !b.getDue().isAfter(date)) {
                total += b.getAmountSen();
            }
        }
        return total;
    }

    public boolean anyLate(String username, LocalDate today) {
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getUsername().equals(username) && items[i].isLate(today)) {
                return true;
            }
        }
        return false;
    }

    public int countForUser(String username) {
        int n = 0;
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getUsername().equals(username)) {
                n++;
            }
        }
        return n;
    }
}
