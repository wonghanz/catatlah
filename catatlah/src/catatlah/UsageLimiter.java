package catatlah;

import java.time.LocalDate;

/**
 * Daily AI allowance per user: 20 replies a day.
 * Counts reset at midnight Malaysia time. Stored in usage.txt as username|date|count.
 */
public class UsageLimiter {

    public static final int BASE_DAILY = 20;

    private String[] usernames = new String[8];
    private LocalDate[] days = new LocalDate[8];
    private int[] counts = new int[8];
    private int rowCount = 0;

    public int dailyLimit(User user) {
        return BASE_DAILY;
    }

    public int used(String username, LocalDate today) {
        int i = indexOf(username);
        return i >= 0 && today.equals(days[i]) ? counts[i] : 0;
    }

    public int remaining(User user, LocalDate today) {
        return Math.max(0, dailyLimit(user) - used(user.getUsername(), today));
    }

    /** Takes one reply from today's allowance. Returns false when nothing is left. */
    public boolean tryUse(User user, LocalDate today) {
        if (remaining(user, today) <= 0) {
            return false;
        }
        set(user.getUsername(), today, used(user.getUsername(), today) + 1);
        return true;
    }

    public void reset(String username, LocalDate today) {
        set(username, today, 0);
    }

    /** Used when loading usage.txt. */
    public void set(String username, LocalDate day, int count) {
        int i = indexOf(username);
        if (i < 0) {
            if (rowCount == usernames.length) {
                grow();
            }
            i = rowCount++;
            usernames[i] = username;
        }
        days[i] = day;
        counts[i] = Math.max(0, count);
    }

    private void grow() {
        int n = usernames.length * 2;
        String[] u = new String[n];
        LocalDate[] d = new LocalDate[n];
        int[] c = new int[n];
        for (int i = 0; i < rowCount; i++) {
            u[i] = usernames[i];
            d[i] = days[i];
            c[i] = counts[i];
        }
        usernames = u;
        days = d;
        counts = c;
    }

    private int indexOf(String username) {
        for (int i = 0; i < rowCount; i++) {
            if (usernames[i].equals(username)) {
                return i;
            }
        }
        return -1;
    }

    public int size() {
        return rowCount;
    }

    /** usage.txt row i: username|date|count */
    public String[] fields(int i) {
        return new String[]{usernames[i], days[i].toString(), Integer.toString(counts[i])};
    }
}
