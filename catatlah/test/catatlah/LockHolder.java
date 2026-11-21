package catatlah;

import java.nio.file.Path;

/** A second process for the lock test: holds data/.lock until it is killed. */
final class LockHolder {

    private LockHolder() {
    }

    public static void main(String[] args) throws Exception {
        new DataStore(Path.of(args[0]));
        System.out.println("locked");
        System.out.flush();
        Thread.sleep(8000);
    }
}
