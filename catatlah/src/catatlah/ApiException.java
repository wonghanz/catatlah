package catatlah;

/** An API request that cannot be served. The status goes to the browser with the message as {"error": ...}. */
public class ApiException extends Exception {

    private static final long serialVersionUID = 1L;

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
