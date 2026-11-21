package catatlah;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/**
 * Eight one-time codes for a lost phone. They are shown once, when two-factor is turned on, and only
 * their SHA-256 hashes are stored, so the file never contains a usable code. Typed back with or without
 * the dash, in any case.
 */
public final class RecoveryCodes {

    static final int COUNT = 8;
    private static final int LENGTH = 10;
    /** No 0/O or 1/I: a recovery code is read off paper and typed by hand. */
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private RecoveryCodes() {
    }

    /** Eight codes like "K7MPQ-2XRT9". */
    public static String[] make() {
        String[] codes = new String[COUNT];
        for (int i = 0; i < COUNT; i++) {
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < LENGTH; j++) {
                if (j == 5) {
                    sb.append('-');
                }
                sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            }
            codes[i] = sb.toString();
        }
        return codes;
    }

    /** The hex SHA-256 of a normalised code: upper case, no dash, no spaces. */
    public static String hash(String code) {
        byte[] digest;
        try {
            digest = MessageDigest.getInstance("SHA-256").digest(normalise(code).getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
        return PasswordHasher.hex(digest);
    }

    static String normalise(String code) {
        if (code == null) {
            return "";
        }
        return code.toUpperCase().replace("-", "").replace(" ", "").trim();
    }
}
