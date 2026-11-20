package catatlah;

import java.time.LocalDate;

/**
 * One account: a row in users.txt with the username and the password's hash.
 * There are no roles. Everyone who signs up keeps their own ledger.
 */
public final class User {

    private final String username;
    private String passwordHash;
    private final LocalDate created;

    public User(String username, String passwordHash, LocalDate created) {
        if (!validUsername(username)) {
            throw new IllegalArgumentException("Invalid username " + username);
        }
        this.username = username;
        this.passwordHash = passwordHash;
        this.created = created;
    }

    /** 3 to 20 characters: lowercase letters, digits and underscore. */
    public static boolean validUsername(String name) {
        if (name == null || name.length() < 3 || name.length() > 20) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_')) {
                return false;
            }
        }
        return true;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public LocalDate getCreated() {
        return created;
    }

    /** users.txt: username|passwordHash|created */
    public String[] toFields() {
        return new String[]{username, passwordHash, created.toString()};
    }

    public static User fromFields(String[] f) {
        if (f.length < 3) {
            throw new IllegalArgumentException("User line has " + f.length + " fields, expected 3");
        }
        return new User(f[0], f[1], LocalDate.parse(f[2]));
    }
}
