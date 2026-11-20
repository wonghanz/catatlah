package catatlah;

/** Money friends owe each user, in a plain array with a counter. */
public class ReceivableBook {

    private Receivable[] items = new Receivable[8];
    private int itemCount = 0;
    private int nextNumber = 1;

    public int size() {
        return itemCount;
    }

    public Receivable get(int index) {
        if (index < 0 || index >= itemCount) {
            throw new IndexOutOfBoundsException("No receivable at " + index);
        }
        return items[index];
    }

    public String newId() {
        return "R" + InstalmentBook.pad4(nextNumber++);
    }

    public void add(Receivable receivable) {
        if (itemCount == items.length) {
            Receivable[] bigger = new Receivable[items.length * 2];
            for (int i = 0; i < itemCount; i++) {
                bigger[i] = items[i];
            }
            items = bigger;
        }
        items[itemCount++] = receivable;
        nextNumber = Math.max(nextNumber, InstalmentBook.numberOf(receivable.getId()) + 1);
    }

    /** This user's records, earliest due date first. */
    public Receivable[] forUser(String username, boolean openOnly) {
        int n = 0;
        for (int i = 0; i < itemCount; i++) {
            if (belongs(items[i], username, openOnly)) {
                n++;
            }
        }
        Receivable[] out = new Receivable[n];
        int k = 0;
        for (int i = 0; i < itemCount; i++) {
            if (belongs(items[i], username, openOnly)) {
                out[k++] = items[i];
            }
        }
        for (int i = 1; i < out.length; i++) {
            Receivable key = out[i];
            int j = i - 1;
            while (j >= 0 && out[j].getDue().isAfter(key.getDue())) {
                out[j + 1] = out[j];
                j--;
            }
            out[j + 1] = key;
        }
        return out;
    }

    private static boolean belongs(Receivable r, String username, boolean openOnly) {
        return r.getUsername().equals(username) && (!openOnly || r.getStatus().equals("OPEN"));
    }

    public Receivable findForUser(String username, String id) {
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getId().equalsIgnoreCase(id) && items[i].getUsername().equals(username)) {
                return items[i];
            }
        }
        return null;
    }

    public long openTotal(String username) {
        long total = 0;
        for (int i = 0; i < itemCount; i++) {
            if (belongs(items[i], username, true)) {
                total += items[i].getAmountSen();
            }
        }
        return total;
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
