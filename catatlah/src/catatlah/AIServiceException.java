package catatlah;

/**
 * Thrown by AIHelper when the AI service cannot be used: no API key in config.txt, no internet,
 * a bad reply or an error from the service. Callers catch it, show a clear fallback message and
 * keep the rest of the program working.
 */
public class AIServiceException extends Exception {

    private static final long serialVersionUID = 1L;

    public AIServiceException(String message) {
        super(message);
    }

    public AIServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
