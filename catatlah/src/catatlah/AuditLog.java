package catatlah;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;

/**
 * Append-only record of every change, in audit.txt:
 * seq|time|username|action|detail|previousHash|hash
 * Each hash is SHA-256 of the line before it plus this line, so editing or deleting an old line
 * breaks the chain and "Verify audit log" reports where. (Tamper-evident, not tamper-proof:
 * someone who rewrites the whole file can rebuild the chain.)
 */
public class AuditLog {

    private static final String GENESIS = "0000000000000000";
    /** Lines written now carry "2:" before the digest; lines without it use the first (delimiter-unsafe) rule. */
    private static final String DIGEST_V2 = "2:";

    private final Path file;
    /** "seq|hash" of the last saved entry: without it, deleting the tail of the log verifies as intact. */
    private final Path headFile;
    private long lastSeq = 0;
    private String lastHash = GENESIS;
    private long anchorSeq = -1;
    private String anchorHash;
    private String problem;

    public AuditLog(Path file) throws IOException {
        this.file = file;
        this.headFile = file.resolveSibling("audit.head");
        scan();
        if (loadAnchor()) {
            if (!Files.isRegularFile(file)) {
                problem = "BROKEN: the audit log is missing but the saved marker says " + anchorSeq
                        + " entries were written.";
            } else if (lastSeq < anchorSeq) {
                problem = "BROKEN: the audit log ends at entry " + lastSeq + " but the saved marker says " + anchorSeq
                        + " (lines were removed).";
            } else if (lastSeq == anchorSeq && !anchorHash.equals(lastHash)) {
                problem = "BROKEN: the last entry does not match the saved marker (it was replaced).";
            }
        }
    }

    /** Remembers the last complete entry in the file. */
    private void scan() throws IOException {
        lastSeq = 0;
        lastHash = GENESIS;
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                line = TxtCodec.stripBom(line);
                first = false;
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] f = TxtCodec.split(line);
                if (f.length == 7) {
                    try {
                        lastSeq = Long.parseLong(f[0]);
                        lastHash = f[6];
                    } catch (NumberFormatException ignored) {
                        // a broken line is reported by verify()
                    }
                }
            }
            if (first) {
                return;
            }
        }
    }

    /**
     * A crash in the middle of an append leaves a partial line with no digest. Without this, the next
     * entry is glued onto it and the chain is broken for good. The partial line was never completed, so
     * cutting back to the last newline restores the chain; a comment records what happened.
     */
    private void repairIncompleteTail() throws IOException {
        if (!Files.isRegularFile(file)) {
            return;
        }
        byte[] bytes = Files.readAllBytes(file);
        if (bytes.length == 0 || bytes[bytes.length - 1] == '\n') {
            return;
        }
        int cut = 0;
        for (int i = bytes.length - 1; i >= 0; i--) {
            if (bytes[i] == '\n') {
                cut = i + 1;
                break;
            }
        }
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
            channel.truncate(cut);
        }
        Files.writeString(file, "# recovered: an incomplete line was removed before this save\n",
                StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        scan();
    }

    /** Reads audit.head ("seq|hash") into the anchor fields. Returns false when there is no usable marker. */
    private boolean loadAnchor() throws IOException {
        if (!Files.isRegularFile(headFile)) {
            return false;
        }
        String line = Files.readString(headFile, StandardCharsets.UTF_8).trim();
        String[] f = line.split("\\|");
        if (f.length != 2) {
            return false;
        }
        try {
            anchorSeq = Long.parseLong(f[0]);
        } catch (NumberFormatException e) {
            return false;
        }
        anchorHash = f[1];
        return true;
    }

    /** Why the log looks shortened or replaced, or null. Set when the file is loaded. */
    public String getProblem() {
        return problem;
    }

    /** Writes the marker after a successful append, so a removed tail can be detected next time. */
    private void writeAnchor() throws IOException {
        Path tmp = headFile.resolveSibling("audit.head.tmp");
        Files.writeString(tmp, lastSeq + "|" + lastHash + "\n", StandardCharsets.UTF_8);
        try {
            Files.move(tmp, headFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, headFile, StandardCopyOption.REPLACE_EXISTING);
        }
        anchorSeq = lastSeq;
        anchorHash = lastHash;
        problem = null;
    }

    public void record(String username, String action, String detail) throws IOException {
        repairIncompleteTail();
        long seq = lastSeq + 1;
        String time = LocalDateTime.now(LedgerApp.ZONE).withNano(0).toString();
        String[] f = {Long.toString(seq), time, username, action, Sanitizer.clean(detail, 200), lastHash, ""};
        f[6] = DIGEST_V2 + sha256(escapedBody(f));
        if (!Files.exists(file)) {
            Files.writeString(file, "# CATATLAH audit v1: seq|time|username|action|detail|previousHash|hash\n",
                    StandardCharsets.UTF_8);
        }
        Files.writeString(file, TxtCodec.join(f) + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        lastSeq = seq;
        lastHash = f[6];
        writeAnchor();
    }

    /**
     * The text that is hashed: the first six fields in their escaped on-disk form, so a '|' inside a
     * detail can never be moved into the neighbouring field while keeping the same digest.
     */
    private static String escapedBody(String[] f) {
        return TxtCodec.join(new String[]{f[0], f[1], f[2], f[3], f[4], f[5]});
    }

    /**
     * The first format hashed the raw fields joined by '|', which let a '|' inside a detail be moved
     * between fields with the digest unchanged. Old lines are still accepted with that rule; new lines
     * are written with {@link #escapedBody}.
     */
    private static String legacyBody(String[] f) {
        return f[0] + "|" + f[1] + "|" + f[2] + "|" + f[3] + "|" + f[4] + "|" + f[5];
    }

    /**
     * The last few things one student did, newest first, as "time|plain words". Only that student's rows are
     * read, so the history can be shown on their own Settings page.
     */
    public String[] recentFor(String username, int max) throws IOException {
        if (!Files.isRegularFile(file) || max <= 0) {
            return new String[0];
        }
        String[] ring = new String[max];
        int count = 0;
        int next = 0;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = TxtCodec.stripBom(line);
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] f = TxtCodec.split(line);
                if (f.length != 7 || !f[2].equals(username)) {
                    continue;
                }
                ring[next] = f[1] + "|" + words(f[3], f[4]);
                next = (next + 1) % max;
                if (count < max) {
                    count++;
                }
            }
        }
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            out[i] = ring[(next - count + i + max * 2) % max];
        }
        for (int i = 0; i < count / 2; i++) {
            String swap = out[i];
            out[i] = out[count - 1 - i];
            out[count - 1 - i] = swap;
        }
        return out;
    }

    /** One audit action in words a student would use. */
    static String words(String action, String detail) {
        switch (action) {
            case "REGISTER":
                return "Created the account";
            case "LOGIN":
                return "Signed in";
            case "LOGOUT":
                return "Signed out";
            case "ADD":
                return entryWords("Added", detail);
            case "EDIT":
                return "Changed an entry" + tail(detail);
            case "DELETE":
                return "Deleted an entry" + tail(detail);
            case "UNDO":
                return "Undid a change (" + detail + ")";
            case "PASSWORD_CHANGED":
                return "Changed the password";
            case "2FA_SETUP":
                return "Started two-factor setup";
            case "2FA_ENABLED":
                return "Turned two-factor on";
            case "2FA_DISABLED":
                return "Turned two-factor off";
            case "LOGIN_2FA_FAILED":
                return "A two-factor code was wrong";
            case "LOGIN_RECOVERY_CODE":
                return "Signed in with a recovery code";
            case "ADD_OWED":
                return "Recorded money a friend owes you";
            case "OWED_PAID":
                return "Marked money owed as paid";
            case "OWED_WRITTEN_OFF":
                return "Wrote off money a friend owed";
            case "REMINDER_SENT":
                return "Copied a reminder to send";
            case "ADD_INSTALMENT":
                return "Added an instalment";
            case "INSTALMENT_PAID":
                return "Marked an instalment as paid";
            default:
                return action.toLowerCase().replace('_', ' ') + tail(detail);
        }
    }

    private static String tail(String detail) {
        return detail == null || detail.isBlank() ? "" : " (" + detail + ")";
    }

    private static String entryWords(String verb, String detail) {
        String[] parts = detail == null ? new String[0] : detail.split(" ");
        if (parts.length >= 3) {
            try {
                long sen = Long.parseLong(parts[2]);
                String kind = parts[1].equals("EXPENSE") ? "an expense" : "income";
                return verb + " " + kind + " of " + MoneyUtil.format(sen) + " (" + parts[0] + ")";
            } catch (NumberFormatException ignored) {
                // fall through to the raw detail
            }
        }
        return verb + " an entry" + tail(detail);
    }

    /** "OK: n entries" or a description of the first broken line. */
    public String verify() throws IOException {
        if (!Files.isRegularFile(file)) {
            if (loadAnchor() && anchorSeq > 0) {
                return "BROKEN: the audit log is missing but the saved marker says " + anchorSeq
                        + " entries were written.";
            }
            return "OK: the audit log is empty.";
        }
        boolean hasAnchor = loadAnchor();
        String previous = GENESIS;
        long expectedSeq = 1;
        int lineNo = 0;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = TxtCodec.stripBom(line);
                lineNo++;
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] f = TxtCodec.split(line);
                if (f.length != 7) {
                    return "BROKEN at line " + lineNo + ": wrong number of fields.";
                }
                if (!f[0].equals(Long.toString(expectedSeq))) {
                    return "BROKEN at line " + lineNo + ": expected entry " + expectedSeq + ", found " + f[0]
                            + " (a line was removed or moved).";
                }
                if (!f[5].equals(previous)) {
                    return "BROKEN at line " + lineNo + ": it does not follow the line before it.";
                }
                String digest = f[6];
                boolean intact = digest.startsWith(DIGEST_V2)
                        ? sha256(escapedBody(f)).equals(digest.substring(DIGEST_V2.length()))
                        : sha256(legacyBody(f)).equals(digest);
                if (!intact) {
                    return "BROKEN at line " + lineNo + ": the line was edited after it was written.";
                }
                previous = f[6];
                expectedSeq++;
            }
        }
        long counted = expectedSeq - 1;
        if (hasAnchor) {
            if (counted < anchorSeq) {
                return "BROKEN: the audit log has " + counted + " entries but the saved marker says " + anchorSeq
                        + " (lines were removed).";
            }
            if (counted == anchorSeq && !anchorHash.equals(previous)) {
                return "BROKEN: the last entry does not match the saved marker (it was replaced).";
            }
        }
        return "OK: " + counted + " entries, chain intact.";
    }

    public long getLastSeq() {
        return lastSeq;
    }

    static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return PasswordHasher.hex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
