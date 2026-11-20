package catatlah;

import java.security.SecureRandom;

/**
 * Logged-in browsers. Each session is a random 256-bit token kept in memory (never on disk) in
 * parallel arrays. A session ends after 2 hours without use or 12 hours in total, or on log out.
 */
public final class SessionStore {

    public static final long IDLE_MILLIS = 2 * 60 * 60 * 1000L;
    public static final long MAX_MILLIS = 12 * 60 * 60 * 1000L;
    private static final SecureRandom RANDOM = new SecureRandom();

    private String[] tokens = new String[16];
    private String[] usernames = new String[16];
    private long[] created = new long[16];
    private long[] lastSeen = new long[16];
    private int count = 0;

    public String create(String username) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = PasswordHasher.hex(bytes);
        removeExpired(System.currentTimeMillis());
        if (count == tokens.length) {
            int n = tokens.length * 2;
            String[] t2 = new String[n];
            String[] u2 = new String[n];
            long[] c2 = new long[n];
            long[] l2 = new long[n];
            for (int i = 0; i < count; i++) {
                t2[i] = tokens[i];
                u2[i] = usernames[i];
                c2[i] = created[i];
                l2[i] = lastSeen[i];
            }
            tokens = t2;
            usernames = u2;
            created = c2;
            lastSeen = l2;
        }
        long now = System.currentTimeMillis();
        tokens[count] = token;
        usernames[count] = username;
        created[count] = now;
        lastSeen[count] = now;
        count++;
        return token;
    }

    /** The username for a live token, or null. Using a session keeps it alive. */
    public String find(String token) {
        if (token == null || token.length() != 64) {
            return null;
        }
        long now = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            if (java.security.MessageDigest.isEqual(tokens[i].getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                    token.getBytes(java.nio.charset.StandardCharsets.US_ASCII))) {
                if (now - lastSeen[i] > IDLE_MILLIS || now - created[i] > MAX_MILLIS) {
                    remove(i);
                    return null;
                }
                lastSeen[i] = now;
                return usernames[i];
            }
        }
        return null;
    }

    public void end(String token) {
        for (int i = 0; i < count; i++) {
            if (tokens[i].equals(token)) {
                remove(i);
                return;
            }
        }
    }

    /** Ends every session of a user (after a password change). */
    public void endAll(String username) {
        for (int i = count - 1; i >= 0; i--) {
            if (usernames[i].equals(username)) {
                remove(i);
            }
        }
    }

    private void removeExpired(long now) {
        for (int i = count - 1; i >= 0; i--) {
            if (now - lastSeen[i] > IDLE_MILLIS || now - created[i] > MAX_MILLIS) {
                remove(i);
            }
        }
    }

    private void remove(int index) {
        for (int j = index; j < count - 1; j++) {
            tokens[j] = tokens[j + 1];
            usernames[j] = usernames[j + 1];
            created[j] = created[j + 1];
            lastSeen[j] = lastSeen[j + 1];
        }
        count--;
        tokens[count] = null;
        usernames[count] = null;
    }

    public int size() {
        return count;
    }
}
