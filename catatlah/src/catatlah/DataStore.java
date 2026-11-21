package catatlah;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;

/**
 * Reads and writes the .txt database in the data folder. One record per line, fields separated by |
 * (see FILE_FORMATS.md). Files are written to a temporary file first and then moved into place, so a
 * crash never leaves a half-written file. A line that cannot be read is skipped with a warning, and the
 * original file is kept as name.bad-backup before it is saved again.
 */
public final class DataStore {

    public static final String USERS = "users.txt";
    public static final String ENTRIES = "entries.txt";
    public static final String PROFILES = "profiles.txt";
    public static final String INSTALMENTS = "instalments.txt";
    public static final String RECEIVABLES = "receivables.txt";
    public static final String USAGE = "usage.txt";
    public static final String AUDIT = "audit.txt";
    public static final String AI_LOG = "ai_log.txt";

    private static final String[] HEADERS = {
            USERS, "# CATATLAH users v2: username|passwordHash|created",
            ENTRIES, "# CATATLAH entries v1: id|username|type|amountSen|category-or-from|description|date|source",
            PROFILES, "# CATATLAH profiles v2: username|cashSen|paydayDay|budgetSen|goalTitle|goalTargetSen|goalSavedSen"
                    + "|goalDeadline|emergencySen|age|tourDone",
            INSTALMENTS, "# CATATLAH instalments v1: id|username|provider|amountSen|due|paid",
            RECEIVABLES, "# CATATLAH receivables v1: id|username|debtor|amountSen|item|due|status|reminderDates",
            USAGE, "# CATATLAH usage v1: username|date|count"};

    private final Path dir;
    private String[] warnings = new String[4];
    private int warningCount = 0;
    private String[] damaged = new String[4];
    private int damagedCount = 0;

    public DataStore(Path dir) throws IOException {
        this.dir = dir;
        Files.createDirectories(dir);
        Files.createDirectories(reportsDir());
    }

    public Path getDir() {
        return dir;
    }

    public Path file(String name) {
        return dir.resolve(name);
    }

    public Path reportsDir() {
        return dir.resolve("reports");
    }

    // ---------------------------------------------------------------- load

    public void loadAll(UserRegistry users, Ledger ledger, ProfileBook profiles, InstalmentBook instalments,
                        ReceivableBook receivables, UsageLimiter usage) throws IOException {
        for (String[] f : readRows(USERS)) {
            try {
                users.add(User.fromFields(f));
            } catch (RuntimeException e) {
                warn(USERS, f, e);
            }
        }
        for (String[] f : readRows(ENTRIES)) {
            try {
                ledger.add(LedgerRecord.fromFields(f));
            } catch (RuntimeException e) {
                warn(ENTRIES, f, e);
            }
        }
        for (String[] f : readRows(PROFILES)) {
            try {
                profiles.add(Profile.fromFields(f));
            } catch (RuntimeException e) {
                warn(PROFILES, f, e);
            }
        }
        for (String[] f : readRows(INSTALMENTS)) {
            try {
                instalments.add(Instalment.fromFields(f));
            } catch (RuntimeException e) {
                warn(INSTALMENTS, f, e);
            }
        }
        for (String[] f : readRows(RECEIVABLES)) {
            try {
                receivables.add(Receivable.fromFields(f));
            } catch (RuntimeException e) {
                warn(RECEIVABLES, f, e);
            }
        }
        for (String[] f : readRows(USAGE)) {
            try {
                usage.set(f[0], LocalDate.parse(f[1]), Integer.parseInt(f[2]));
            } catch (RuntimeException e) {
                warn(USAGE, f, e);
            }
        }
        for (int i = 0; i < damagedCount; i++) {
            Path original = file(damaged[i]);
            Files.copy(original, file(damaged[i] + ".bad-backup"), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** All data lines of a file, split into fields. Comment lines (#) and blank lines are skipped. */
    String[][] readRows(String name) throws IOException {
        Path path = file(name);
        String[][] rows = new String[16][];
        int count = 0;
        if (!Files.isRegularFile(path)) {
            return new String[0][];
        }
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                if (count == rows.length) {
                    String[][] bigger = new String[rows.length * 2][];
                    for (int i = 0; i < count; i++) {
                        bigger[i] = rows[i];
                    }
                    rows = bigger;
                }
                rows[count++] = TxtCodec.split(line);
            }
        }
        String[][] out = new String[count][];
        for (int i = 0; i < count; i++) {
            out[i] = rows[i];
        }
        return out;
    }

    private void warn(String name, String[] fields, RuntimeException e) {
        String first = fields.length > 0 ? fields[0] : "?";
        addWarning(name + ": skipped the line starting '" + Sanitizer.clean(first, 20) + "' (" + e.getMessage()
                + "). The original file is kept as " + name + ".bad-backup");
        for (int i = 0; i < damagedCount; i++) {
            if (damaged[i].equals(name)) {
                return;
            }
        }
        if (damagedCount == damaged.length) {
            String[] bigger = new String[damaged.length * 2];
            for (int i = 0; i < damagedCount; i++) {
                bigger[i] = damaged[i];
            }
            damaged = bigger;
        }
        damaged[damagedCount++] = name;
    }

    /** Adds a warning raised outside the .txt readers (for example a broken audit chain). */
    public void warn(String message) {
        addWarning(message);
    }

    private void addWarning(String w) {
        if (warningCount == warnings.length) {
            String[] bigger = new String[warnings.length * 2];
            for (int i = 0; i < warningCount; i++) {
                bigger[i] = warnings[i];
            }
            warnings = bigger;
        }
        warnings[warningCount++] = w;
    }

    public String[] getWarnings() {
        String[] out = new String[warningCount];
        for (int i = 0; i < warningCount; i++) {
            out[i] = warnings[i];
        }
        return out;
    }

    // ---------------------------------------------------------------- save

    public void saveAll(UserRegistry users, Ledger ledger, ProfileBook profiles, InstalmentBook instalments,
                        ReceivableBook receivables, UsageLimiter usage) throws IOException {
        String[][] rows = new String[users.size()][];
        for (int i = 0; i < users.size(); i++) {
            rows[i] = users.get(i).toFields();
        }
        writeRows(USERS, rows);

        rows = new String[ledger.size()][];
        for (int i = 0; i < ledger.size(); i++) {
            rows[i] = ledger.get(i).toFields();
        }
        writeRows(ENTRIES, rows);

        rows = new String[profiles.size()][];
        for (int i = 0; i < profiles.size(); i++) {
            rows[i] = profiles.get(i).toFields();
        }
        writeRows(PROFILES, rows);

        rows = new String[instalments.size()][];
        for (int i = 0; i < instalments.size(); i++) {
            rows[i] = instalments.get(i).toFields();
        }
        writeRows(INSTALMENTS, rows);

        rows = new String[receivables.size()][];
        for (int i = 0; i < receivables.size(); i++) {
            rows[i] = receivables.get(i).toFields();
        }
        writeRows(RECEIVABLES, rows);

        rows = new String[usage.size()][];
        for (int i = 0; i < usage.size(); i++) {
            rows[i] = usage.fields(i);
        }
        writeRows(USAGE, rows);
    }

    /** Writes the header and the rows to name.tmp, then moves it over the real file. */
    void writeRows(String name, String[][] rows) throws IOException {
        Path target = file(name);
        Path tmp = file(name + ".tmp");
        try (BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            w.write(header(name));
            w.newLine();
            for (String[] row : rows) {
                w.write(TxtCodec.join(row));
                w.newLine();
            }
        }
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String header(String name) {
        for (int i = 0; i < HEADERS.length; i += 2) {
            if (HEADERS[i].equals(name)) {
                return HEADERS[i + 1];
            }
        }
        return "# CATATLAH " + name;
    }

    /** Saves a report as a .txt file in the reports folder and returns its path. */
    public Path saveReport(String fileName, String text) throws IOException {
        String safe = fileName.replaceAll("[^A-Za-z0-9_.-]", "_");
        Path path = reportsDir().resolve(safe);
        Files.writeString(path, text, StandardCharsets.UTF_8);
        return path;
    }
}
