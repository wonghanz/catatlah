package catatlah.share;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;

/**
 * Signed, expiring, unlisted share tokens: base64url(subject|expiry) + "." + HMAC-SHA256.
 */
public final class SignedLinks {

    private final byte[] key;
    private final Clock clock;

    public SignedLinks(byte[] key, Clock clock) {
        if (key == null || key.length < 32) {
            throw new IllegalArgumentException("Signing key must be at least 32 bytes");
        }
        this.key = key.clone();
        this.clock = clock;
    }

    public String issue(String subject, long ttlSeconds) {
        if (subject.contains("|")) {
            throw new IllegalArgumentException("Subject must not contain '|'");
        }
        long exp = Instant.now(clock).getEpochSecond() + ttlSeconds;
        String body = b64(subject + "|" + exp);
        return body + "." + sign(body);
    }

    /** Returns the subject, or null when the token is forged, malformed or expired. */
    public String verify(String token) {
        if (token == null) {
            return null;
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot != token.lastIndexOf('.')) {
            return null;
        }
        String body = token.substring(0, dot);
        String sig = token.substring(dot + 1);
        if (!MessageDigest.isEqual(sign(body).getBytes(StandardCharsets.US_ASCII),
                sig.getBytes(StandardCharsets.US_ASCII))) {
            return null;
        }
        String decoded;
        try {
            decoded = new String(Base64.getUrlDecoder().decode(body), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
        int bar = decoded.lastIndexOf('|');
        if (bar <= 0) {
            return null;
        }
        long exp;
        try {
            exp = Long.parseLong(decoded.substring(bar + 1));
        } catch (NumberFormatException e) {
            return null;
        }
        if (Instant.now(clock).getEpochSecond() > exp) {
            return null;
        }
        return decoded.substring(0, bar);
    }

    private String sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String b64(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }
}
