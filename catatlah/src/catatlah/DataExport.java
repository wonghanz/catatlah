package catatlah;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Takes a copy of the .txt database out of the app, with a manifest that proves the copy is the same
 * one that was exported: one SHA-256 per file plus a root hash over all of them.
 *
 * <p>{@code catatlah --export <folder>} writes the copy; {@code catatlah --verify-export <folder>}
 * recomputes every hash and says OK, MISSING or CHANGED. Reports are left out because they are derived
 * from these files and can be regenerated.
 */
public final class DataExport {

    static final String MANIFEST = "manifest.txt";
    private static final String[] FILES = {
            DataStore.USERS, DataStore.ENTRIES, DataStore.PROFILES, DataStore.INSTALMENTS,
            DataStore.RECEIVABLES, DataStore.USAGE, DataStore.SPLITS, DataStore.AUDIT, "audit.head", DataStore.AI_LOG,
            ChatStore.SESSIONS_FILE, ChatStore.MESSAGES_FILE, ChatStore.MEMOS_FILE};

    private DataExport() {
    }

    /** Copies the data files into outDir and writes manifest.txt. Returns 0, or 2 when there is nothing to copy. */
    public static int export(Path dataDir, Path outDir, String stamp, PrintStream out) throws IOException {
        int available = 0;
        for (String name : FILES) {
            if (Files.isRegularFile(dataDir.resolve(name))) {
                available++;
            }
        }
        if (available == 0) {
            // Checked before the target is touched: a typo in the data folder must not wipe a good export.
            out.println("Nothing to export: no data files in " + dataDir);
            return 2;
        }
        Files.createDirectories(outDir);
        String refusal = clearForExport(outDir);
        if (refusal != null) {
            out.println(refusal);
            return 2;
        }
        StringBuilder body = new StringBuilder();
        int copied = 0;
        for (String name : FILES) {
            Path from = dataDir.resolve(name);
            if (!Files.isRegularFile(from)) {
                continue;
            }
            byte[] bytes = Files.readAllBytes(from);
            Files.write(outDir.resolve(name), bytes);
            body.append(name).append('|').append(hash(bytes)).append('|').append(bytes.length).append('\n');
            copied++;
        }
        StringBuilder manifest = new StringBuilder();
        manifest.append("# CATATLAH export v1\n");
        manifest.append("# from ").append(dataDir.toAbsolutePath()).append(" at ").append(stamp).append('\n');
        manifest.append("# name|sha256|bytes\n");
        manifest.append(body);
        manifest.append("root|").append(hash(body.toString())).append('\n');
        Files.writeString(outDir.resolve(MANIFEST), manifest, StandardCharsets.UTF_8);
        out.println("Exported " + copied + " files to " + outDir.toAbsolutePath());
        out.println("  root " + hash(body.toString()));
        return 0;
    }

    /** Recomputes every hash in manifest.txt. Returns 0 when the copy matches, 1 when it does not. */
    public static int verify(Path dir, PrintStream out) throws IOException {
        Path manifest = dir.resolve(MANIFEST);
        if (!Files.isRegularFile(manifest)) {
            out.println("No manifest.txt in " + dir);
            return 2;
        }
        String[] names = new String[16];
        String[] hashes = new String[16];
        String[] sizes = new String[16];
        int count = 0;
        String declaredRoot = null;
        try (BufferedReader reader = Files.newBufferedReader(manifest, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = TxtCodec.stripBom(line).trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] f = line.split("\\|");
                if (f.length == 2 && f[0].equals("root")) {
                    declaredRoot = f[1];
                    continue;
                }
                if (f.length == 3 && !isSimpleName(f[0])) {
                    out.println("The manifest names a file outside the folder: " + f[0]);
                    return 1;
                }
                if (f.length != 3) {
                    out.println("The manifest has a line that is not name|sha256|bytes: " + line);
                    return 1;
                }
                if (count == names.length) {
                    String[] n2 = new String[names.length * 2];
                    String[] h2 = new String[hashes.length * 2];
                    String[] s2 = new String[sizes.length * 2];
                    for (int i = 0; i < count; i++) {
                        n2[i] = names[i];
                        h2[i] = hashes[i];
                        s2[i] = sizes[i];
                    }
                    names = n2;
                    hashes = h2;
                    sizes = s2;
                }
                names[count] = f[0];
                hashes[count] = f[1];
                sizes[count] = f[2];
                count++;
            }
        }
        if (declaredRoot == null) {
            out.println("The manifest has no root hash.");
            return 1;
        }
        StringBuilder body = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < count; i++) {
            body.append(names[i]).append('|').append(hashes[i]).append('|').append(sizes[i]).append('\n');
            Path file = dir.resolve(names[i]);
            if (!Files.isRegularFile(file)) {
                out.println("MISSING " + names[i]);
                ok = false;
                continue;
            }
            byte[] bytes = Files.readAllBytes(file);
            if (!hash(bytes).equals(hashes[i]) || !Long.toString(bytes.length).equals(sizes[i])) {
                out.println("CHANGED " + names[i]);
                ok = false;
            } else {
                out.println("OK      " + names[i]);
            }
        }
        if (!hash(body.toString()).equals(declaredRoot)) {
            out.println("CHANGED the manifest itself (its lines do not add up to the root hash)");
            ok = false;
        }
        // An export is a snapshot: a file that was not in it means the folder is not what was exported.
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path child : stream) {
                String name = child.getFileName().toString();
                if (name.equals(MANIFEST)) {
                    continue;
                }
                boolean listed = false;
                for (int i = 0; i < count; i++) {
                    listed |= names[i].equals(name);
                }
                if (!listed && Files.isRegularFile(child)) {
                    out.println("EXTRA   " + name);
                    ok = false;
                }
            }
        }
        out.println(ok ? "Export verified: " + count + " files match the manifest." : "Export does NOT match its manifest.");
        return ok ? 0 : 1;
    }

    /**
     * An export folder is a snapshot, not a dumping ground: it must be empty, or hold a previous export whose
     * files are then cleared so nothing stale survives. Returns a refusal sentence, or null when it is usable.
     */
    private static String clearForExport(Path outDir) throws IOException {
        String[] names = new String[8];
        int count = 0;
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(outDir)) {
            for (Path child : stream) {
                if (count == names.length) {
                    String[] bigger = new String[names.length * 2];
                    for (int i = 0; i < count; i++) {
                        bigger[i] = names[i];
                    }
                    names = bigger;
                }
                names[count++] = child.getFileName().toString();
            }
        }
        if (count == 0) {
            return null;
        }
        boolean previousExport = false;
        for (int i = 0; i < count; i++) {
            previousExport |= names[i].equals(MANIFEST);
        }
        if (!previousExport) {
            return "That folder is not empty and is not a previous export. Use an empty folder.";
        }
        for (int i = 0; i < count; i++) {
            if (isSimpleName(names[i])) {
                Files.deleteIfExists(outDir.resolve(names[i]));
            }
        }
        return null;
    }

    /** A name a manifest may point at: no folders, no "..", nothing that escapes the export folder. */
    private static boolean isSimpleName(String name) {
        return !name.isEmpty() && !name.contains("/") && !name.contains("\\") && !name.contains("..");
    }

    /**
     * Puts a verified export back into a data folder. It verifies first and refuses on any mismatch, so a
     * damaged or edited export can never half-replace a real book.
     */
    public static int restore(Path exportDir, Path dataDir, boolean force, PrintStream out) throws IOException {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        PrintStream quiet = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        if (verify(exportDir, quiet) != 0) {
            out.println("The export does not match its manifest, so nothing was restored:");
            out.print(buffer.toString(StandardCharsets.UTF_8));
            return 1;
        }
        if (isLocked(dataDir)) {
            out.println("That data folder is in use: " + dataDir.toAbsolutePath());
            out.println("  Stop CATATLAH first, then run --restore again.");
            return 2;
        }
        if (Files.isDirectory(dataDir) && !force && !isEmpty(dataDir)) {
            out.println("The data folder is not empty: " + dataDir.toAbsolutePath());
            out.println("  Stop CATATLAH first, then add --force to replace it from " + exportDir + ".");
            return 2;
        }
        Files.createDirectories(dataDir);
        // The old book's journal and half-written tables must not survive: the next start would replay
        // them over the snapshot we are about to write.
        Files.deleteIfExists(dataDir.resolve(DataStore.COMMIT));
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(dataDir, "*.tmp")) {
            for (Path stale : stream) {
                Files.deleteIfExists(stale);
            }
        }
        String[] names = manifestNames(exportDir);
        for (String name : names) {
            Files.copy(exportDir.resolve(name), dataDir.resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        if (!Files.exists(exportDir.resolve(DataStore.SPLITS))) {
            Files.deleteIfExists(dataDir.resolve(DataStore.SPLITS));
        }
        out.println("Restored " + names.length + " files into " + dataDir.toAbsolutePath());
        out.println("  Start the app again to read the book.");
        return 0;
    }

    /** True when another CATATLAH holds data/.lock, i.e. the book is open right now. */
    private static boolean isLocked(Path dataDir) throws IOException {
        if (!Files.isDirectory(dataDir)) {
            return false;
        }
        Path lockFile = dataDir.resolve(".lock");
        try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(lockFile,
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE)) {
            java.nio.channels.FileLock lock;
            try {
                lock = channel.tryLock();
            } catch (java.nio.channels.OverlappingFileLockException e) {
                return true;
            }
            if (lock == null) {
                return true;
            }
            lock.release();
            return false;
        }
    }

    private static boolean isEmpty(Path dir) throws IOException {
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            return !stream.iterator().hasNext();
        }
    }

    /** The plain file names listed in a manifest, in the order they appear. */
    private static String[] manifestNames(Path dir) throws IOException {
        String[] names = new String[16];
        int count = 0;
        try (BufferedReader reader = Files.newBufferedReader(dir.resolve(MANIFEST), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = TxtCodec.stripBom(line).trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] f = line.split("\\|");
                if (f.length != 3 || !isSimpleName(f[0])) {
                    continue;
                }
                if (count == names.length) {
                    String[] bigger = new String[names.length * 2];
                    for (int i = 0; i < count; i++) {
                        bigger[i] = names[i];
                    }
                    names = bigger;
                }
                names[count++] = f[0];
            }
        }
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            out[i] = names[i];
        }
        return out;
    }

    private static String hash(byte[] bytes) {
        try {
            return PasswordHasher.hex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static String hash(String text) {
        return hash(text.getBytes(StandardCharsets.UTF_8));
    }
}
