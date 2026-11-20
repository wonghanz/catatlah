package catatlah;

/** Thrown by ConsoleUI when the input ends (Ctrl+D, or the end of a test script). The app saves and exits. */
public class EndOfInputException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EndOfInputException() {
        super("Input ended");
    }
}
