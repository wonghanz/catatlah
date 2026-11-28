package catatlah;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Reads and writes the .txt database in the data folder. One record per line, fields separated by |
 * (see FILE_FORMATS.md). Files are written to a temporary file first and then moved into place, so a
 * crash never leaves a half-written file. A line that cannot be read is skipped with a warning, and the
 * original file is kept as name.bad-backup-<stamp> before it is saved again (a later damage never
 * overwrites an earlier copy).
 */
public final class DataStore {

    public static final String USERS = "users.txt";
    public static final String ENTRIES = "entries.txt";
    public static final String PROFILES = "profiles.txt";
    public static final String INSTALMENTS = "instalments.txt";
    public static final String RECEIVABLES = "receivables.txt";
    public static final String USAGE = "usage.txt";
    static final String SPLITS = "split_receipts.txt";
    public static final String AUDIT = "audit.txt";
    public static final String AI_LOG = "ai_log.txt";
    /** Names the save that was in progress, so a crash between two renames is finished on the next start. */
    static final String COMMIT = "commit.txt";

    private static final String[] HEADERS = {
            USERS, "# CATATLAH users v4: username|passwordHash|created|totpSecret|totpOn|recoveryHashes",
            ENTRIES, "# CATATLAH entries v1: id|username|type|amountSen|category-or-from|description|date|source",
            PROFILES, "# CATATLAH profiles v2: username|cashSen|paydayDay|budgetSen|goalTitle|goalTargetSen|goalSavedSen"
                    + "|goalDeadline|emergencySen|age|tourDone",
            INSTALMENTS, "# CATATLAH instalments v1: id|username|provider|amountSen|due|paid",
            RECEIVABLES, "# CATATLAH receivables v1: id|username|debtor|amountSen|item|due|status|reminderDates",
            USAGE, "# CATATLAH usage v1: username|date|count",
            SPLITS, "# CATATLAH split receipts v1: username|draftId|request|reply"};

    private static final String[] TABLES = {USERS, ENTRIES, PROFILES, INSTALMENTS, RECEIVABLES, USAGE, SPLITS};

    /** Data folders this JVM already holds: a test may re-open the same folder, a second process may not. */
    private static String[] LOCKED = new String[8];
    private static int lockedCount = 0;

    private String[][] splitReceipts;
    private final Path dir;
    private FileChannel lockChannel;
    private String[] warnings = new String[4];
    private int warningCount = 0;
    private String[] damaged = new String[4];
    private String[] backups = new String[4];
    private int damagedCount = 0;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

    public DataStore(Path dir) throws IOException {
        this.dir = dir;
        Files.createDirectories(dir);
        Files.createDirectories(reportsDir());
        acquireLock();
        recoverCommit();
        splitReceipts = readRows(SPLITS);
        for (String[] row : splitReceipts) {
            if (row.length != 4) throw new IOException("Incomplete split receipt in " + SPLITS);
        }
    }

    /**
     * Takes data/.lock for the lifetime of this process. Two programs writing the same .txt tables would
     * each rewrite the whole file from their own copy and lose the other's rows.
     */
    private void acquireLock() throws IOException {
        String key = dir.toAbsolutePath().normalize().toString();
        for (int i = 0; i < lockedCount; i++) {
            if (LOCKED[i].equals(key)) {
                return;
            }
        }
        FileChannel channel = FileChannel.open(file(".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock lock;
        try {
            lock = channel.tryLock();
        } catch (OverlappingFileLockException e) {
            lock = null;
        }
        if (lock == null) {
            channel.close();
            throw new IOException("Another CATATLAH is already using " + key + ". Close it first.");
        }
        this.lockChannel = channel;
        if (lockedCount == LOCKED.length) {
            String[] bigger = new String[LOCKED.length * 2];
            for (int i = 0; i < lockedCount; i++) {
                bigger[i] = LOCKED[i];
            }
            LOCKED = bigger;
        }
        LOCKED[lockedCount++] = key;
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
    }

    /** All data lines of a file, split into fields. Comment lines (#) and blank lines are skipped. */
    String[][] readRows(String name) throws IOException {
        Path path = file(name);
        String[][] rows = new String[16][];
        int count = 0;
        if (!Files.exists(path)) {
            return new String[0][];
        }
        if (!Files.isRegularFile(path)) {
            // A folder where a table should be used to read as an empty ledger, and the next save failed
            // half-way. Saying so is better than showing the student a blank book.
            throw new IOException(name + " in the data folder is not a regular file: " + path);
        }
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = TxtCodec.stripBom(line);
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
        String backup = null;
        for (int i = 0; i < damagedCount; i++) {
            if (damaged[i].equals(name)) {
                backup = backups[i];
            }
        }
        if (backup == null) {
            backup = copyBackup(name);
            if (damagedCount == damaged.length) {
                String[] bigger = new String[damaged.length * 2];
                String[] biggerBackups = new String[backups.length * 2];
                for (int i = 0; i < damagedCount; i++) {
                    bigger[i] = damaged[i];
                    biggerBackups[i] = backups[i];
                }
                damaged = bigger;
                backups = biggerBackups;
            }
            damaged[damagedCount] = name;
            backups[damagedCount] = backup;
            damagedCount++;
        }
        addWarning(name + ": skipped the line starting '" + Sanitizer.clean(first, 20) + "' (" + e.getMessage()
                + "). The original file is kept as " + backup);
    }

    /** Copies a damaged file to a name that carries the time, so a second damage keeps both copies. */
    private String copyBackup(String name) {
        String stamp = LocalDateTime.now(LedgerApp.ZONE).format(STAMP);
        String target = name + ".bad-backup-" + stamp;
        int n = 2;
        while (Files.exists(file(target))) {
            target = name + ".bad-backup-" + stamp + "-" + n;
            n++;
        }
        try {
            Files.copy(file(name), file(target));
        } catch (IOException e) {
            return "(could not be copied: " + e.getMessage() + ")";
        }
        return target;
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

    String savedSplit(String username, String draftId, String request) throws ApiException {
        for (String[] row : splitReceipts) {
            if (row[0].equals(username) && row[1].equals(draftId)) {
                if (!row[2].equals(request)) throw new ApiException(409, "This draft was saved with different details.");
                return row[3];
            }
        }
        return null;
    }

    void rememberSplit(String[] receipt) {
        splitReceipts = java.util.Arrays.copyOf(splitReceipts, splitReceipts.length + 1);
        splitReceipts[splitReceipts.length - 1] = receipt;
    }

    void discardLastSplit() {
        splitReceipts = java.util.Arrays.copyOf(splitReceipts, splitReceipts.length - 1);
    }

    // ---------------------------------------------------------------- save

    /**
     * Writes the tables, then swaps them in together under a small journal. The old code renamed
     * the files one by one, so a crash after the second rename left entries.txt new and profiles.txt
     * old; now a crash at any point is completed on the next start from the journal and the .tmp files.
     */
    public void saveAll(UserRegistry users, Ledger ledger, ProfileBook profiles, InstalmentBook instalments,
                        ReceivableBook receivables, UsageLimiter usage) throws IOException {
        String[][][] tables = new String[TABLES.length][][];
        tables[0] = new String[users.size()][];
        for (int i = 0; i < users.size(); i++) {
            tables[0][i] = users.get(i).toFields();
        }
        tables[1] = new String[ledger.size()][];
        for (int i = 0; i < ledger.size(); i++) {
            tables[1][i] = ledger.get(i).toFields();
        }
        tables[2] = new String[profiles.size()][];
        for (int i = 0; i < profiles.size(); i++) {
            tables[2][i] = profiles.get(i).toFields();
        }
        tables[3] = new String[instalments.size()][];
        for (int i = 0; i < instalments.size(); i++) {
            tables[3][i] = instalments.get(i).toFields();
        }
        tables[4] = new String[receivables.size()][];
        for (int i = 0; i < receivables.size(); i++) {
            tables[4][i] = receivables.get(i).toFields();
        }
        tables[5] = new String[usage.size()][];
        for (int i = 0; i < usage.size(); i++) {
            tables[5][i] = usage.fields(i);
        }
        tables[6] = splitReceipts;
        for (int i = 0; i < TABLES.length; i++) {
            writeTmp(TABLES[i], tables[i]);
        }
        writeJournal();
        for (String name : TABLES) {
            moveIntoPlace(name);
        }
        Files.deleteIfExists(file(COMMIT));
    }

    /** Writes the header and the rows to name.tmp and moves it into place. */
    void writeRows(String name, String[][] rows) throws IOException {
        writeTmp(name, rows);
        moveIntoPlace(name);
    }

    private void writeTmp(String name, String[][] rows) throws IOException {
        Path tmp = file(name + ".tmp");
        try (BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            w.write(header(name));
            w.newLine();
            for (String[] row : rows) {
                w.write(TxtCodec.join(row));
                w.newLine();
            }
        }
    }

    private void moveIntoPlace(String name) throws IOException {
        Path target = file(name);
        Path tmp = file(name + ".tmp");
        if (!Files.isRegularFile(tmp)) {
            return;
        }
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void writeJournal() throws IOException {
        StringBuilder sb = new StringBuilder("# CATATLAH commit: the files this save is replacing\n");
        for (String name : TABLES) {
            sb.append(name).append('\n');
        }
        Files.writeString(file(COMMIT), sb.toString(), StandardCharsets.UTF_8);
    }

    /** Finishes a save that was interrupted between two renames. */
    private void recoverCommit() throws IOException {
        Path journal = file(COMMIT);
        if (!Files.isRegularFile(journal)) {
            return;
        }
        String[] lines = new String[8];
        int count = 0;
        try (BufferedReader reader = Files.newBufferedReader(journal, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (count == lines.length) {
                    String[] bigger = new String[lines.length * 2];
                    for (int i = 0; i < count; i++) {
                        bigger[i] = lines[i];
                    }
                    lines = bigger;
                }
                lines[count++] = line;
            }
        }
        int finished = 0;
        for (int i = 0; i < count; i++) {
            String name = lines[i].trim();
            if (name.isEmpty() || name.startsWith("#")) {
                continue;
            }
            if (Files.isRegularFile(file(name + ".tmp"))) {
                moveIntoPlace(name);
                finished++;
            }
        }
        Files.delete(journal);
        addWarning("Finished a save that was interrupted (" + finished + " file(s) put back in place).");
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
