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
    /** Base32 TOTP key, empty when two-factor login was never set up. */
    private String totpSecret = "";
    private boolean totpEnabled;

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

    /** True when this account needs a 6-digit code after the password. */
    public boolean hasTotp() {
        return totpEnabled && !totpSecret.isEmpty();
    }

    public String getTotpSecret() {
        return totpSecret;
    }

    /** Turns the second step on or off; an empty secret always means off. */
    public void setTotp(String secret, boolean enabled) {
        this.totpSecret = secret == null ? "" : secret.trim();
        this.totpEnabled = enabled && !this.totpSecret.isEmpty();
    }

    /** users.txt: username|passwordHash|created|totpSecret|totpOn (the last two were added later). */
    public String[] toFields() {
        return new String[]{username, passwordHash, created.toString(), totpSecret, totpEnabled ? "1" : "0"};
    }

    public static User fromFields(String[] f) {
        if (f.length < 3) {
            throw new IllegalArgumentException("User line has " + f.length + " fields, expected 3 or 5");
        }
        User user = new User(f[0], f[1], LocalDate.parse(f[2]));
        if (f.length >= 5) {
            user.setTotp(f[3], "1".equals(f[4]));
        } else if (f.length == 4) {
            user.setTotp(f[3], false);
        }
        return user;
    }
}
