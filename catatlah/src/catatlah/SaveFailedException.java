package catatlah;

/**
 * Thrown when a change could not be written to the data folder. The in-memory change is rolled back
 * before this is thrown, so the caller can honestly say "nothing was changed" — the previous bug told
 * the user the save worked while the .txt files still held the old data.
 */
public class SaveFailedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public SaveFailedException() {
        super("Could not save to the data folder. Nothing was changed.");
    }
}
