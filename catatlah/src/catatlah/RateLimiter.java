package catatlah;

/**
 * Counts actions per key inside a rolling window, in parallel arrays (no collections allowed).
 * Used to stop one connection from signing up or guessing passwords without limit.
 */
public final class RateLimiter {

    private String[] keys = new String[16];
    private long[] windowStart = new long[16];
    private int[] counts = new int[16];
    private int size = 0;

    /**
     * Counts one attempt for a key. Returns true while the attempts inside the window are below the
     * limit, false once it is reached (the attempt is still counted, so waiting is the only way out).
     */
    public boolean allow(String key, int limit, long windowMillis, long now) {
        if (limit <= 0) {
            return false;
        }
        for (int i = 0; i < size; i++) {
            if (!keys[i].equals(key)) {
                continue;
            }
            if (now - windowStart[i] >= windowMillis) {
                windowStart[i] = now;
                counts[i] = 1;
                return true;
            }
            if (counts[i] >= limit) {
                return false;
            }
            counts[i]++;
            return true;
        }
        add(key, windowMillis, now);
        return true;
    }

    /** Attempts left in the current window for a key (limit when the key is new). */
    public int remaining(String key, int limit, long windowMillis, long now) {
        for (int i = 0; i < size; i++) {
            if (keys[i].equals(key)) {
                if (now - windowStart[i] >= windowMillis) {
                    return limit;
                }
                return Math.max(0, limit - counts[i]);
            }
        }
        return limit;
    }

    private void add(String key, long windowMillis, long now) {
        if (size == keys.length) {
            String[] k2 = new String[keys.length * 2];
            long[] s2 = new long[keys.length * 2];
            int[] c2 = new int[counts.length * 2];
            for (int i = 0; i < size; i++) {
                k2[i] = keys[i];
                s2[i] = windowStart[i];
                c2[i] = counts[i];
            }
            keys = k2;
            windowStart = s2;
            counts = c2;
        }
        keys[size] = key;
        windowStart[size] = now;
        counts[size] = 1;
        size++;
    }

    /** Forgets windows that have fully expired so the arrays do not grow for old callers. */
    public void prune(long now, long windowMillis) {
        for (int i = size - 1; i >= 0; i--) {
            if (now - windowStart[i] >= windowMillis) {
                for (int j = i; j < size - 1; j++) {
                    keys[j] = keys[j + 1];
                    windowStart[j] = windowStart[j + 1];
                    counts[j] = counts[j + 1];
                }
                size--;
                keys[size] = null;
            }
        }
    }

    public int size() {
        return size;
    }
}
