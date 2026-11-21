package catatlah;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Time-based one-time passwords (RFC 6238) for the second login step, written on the JDK's own
 * HmacSHA1 and a Base32 alphabet — no library, and no phone call: any authenticator app can read the
 * otpauth:// link or the key.
 *
 * <p>Codes change every 30 seconds. One step before and one after are accepted, so a phone whose clock
 * is a few seconds off still works; two steps away is refused.
 */
public final class Totp {

    public static final int DIGITS = 6;
    public static final int PERIOD_SECONDS = 30;
    private static final int WINDOW = 1;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Totp() {
    }

    /** A fresh 160-bit secret in Base32 (32 characters), the size RFC 4226 recommends. */
    public static String newSecret() {
        byte[] bytes = new byte[20];
        RANDOM.nextBytes(bytes);
        return base32(bytes);
    }

    /** The six-digit code for a given time, counted in seconds since 1970. */
    public static String code(String secret, long epochSecond) {
        return codeFor(unbase32(secret), epochSecond / PERIOD_SECONDS);
    }

    /** True when the code matches this step or the one before or after it. */
    public static boolean verify(String secret, String code, long epochSecond) {
        if (secret == null || secret.isEmpty() || code == null) {
            return false;
        }
        String given = code.trim().replace(" ", "");
        if (given.length() != DIGITS || !digitsOnly(given)) {
            return false;
        }
        byte[] key;
        try {
            key = unbase32(secret);
        } catch (IllegalArgumentException e) {
            return false;
        }
        long step = epochSecond / PERIOD_SECONDS;
        String expected = "";
        boolean ok = false;
        for (int offset = -WINDOW; offset <= WINDOW; offset++) {
            expected = codeFor(key, step + offset);
            ok |= MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                    given.getBytes(StandardCharsets.US_ASCII));
        }
        return ok;
    }

    /** The link an authenticator app reads (also shown as a key for typing by hand). */
    public static String uri(String account, String secret) {
        return "otpauth://totp/CATATLAH:" + account + "?secret=" + secret + "&issuer=CATATLAH"
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + PERIOD_SECONDS;
    }

    static String codeFor(byte[] key, long step) {
        byte[] counter = new byte[8];
        for (int i = 7; i >= 0; i--) {
            counter[i] = (byte) (step & 0xFF);
            step >>>= 8;
        }
        byte[] hash = hmacSha1(key, counter);
        int offset = hash[hash.length - 1] & 0x0F;
        int binary = ((hash[offset] & 0x7F) << 24)
                | ((hash[offset + 1] & 0xFF) << 16)
                | ((hash[offset + 2] & 0xFF) << 8)
                | (hash[offset + 3] & 0xFF);
        int value = binary % 1_000_000;
        StringBuilder sb = new StringBuilder(Integer.toString(value));
        while (sb.length() < DIGITS) {
            sb.insert(0, '0');
        }
        return sb.toString();
    }

    private static byte[] hmacSha1(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA1 is not available", e);
        }
    }

    private static boolean digitsOnly(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    static String base32(byte[] data) {
        StringBuilder sb = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bits += 8;
            while (bits >= 5) {
                sb.append(ALPHABET.charAt((buffer >> (bits - 5)) & 31));
                bits -= 5;
            }
        }
        if (bits > 0) {
            sb.append(ALPHABET.charAt((buffer << (5 - bits)) & 31));
        }
        return sb.toString();
    }

    static byte[] unbase32(String text) {
        String clean = text.trim().replace(" ", "").replace("=", "").toUpperCase();
        byte[] out = new byte[clean.length() * 5 / 8];
        int buffer = 0;
        int bits = 0;
        int index = 0;
        for (int i = 0; i < clean.length(); i++) {
            int value = ALPHABET.indexOf(clean.charAt(i));
            if (value < 0) {
                throw new IllegalArgumentException("Not a Base32 key: " + text);
            }
            buffer = (buffer << 5) | value;
            bits += 5;
            if (bits >= 8) {
                out[index++] = (byte) ((buffer >> (bits - 8)) & 0xFF);
                bits -= 8;
            }
        }
        return out;
    }
}
