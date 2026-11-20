package catatlah.agent;

import java.util.List;
import java.util.Map;

/**
 * The only boundary between the app and a language model. The provider (Gemini, GLM or another) is an
 * implementation detail behind this interface. Failures throw {@link ModelUnavailableException},
 * and the agent falls back to rules.
 */
public interface ModelClient {

    record Plan(String reply, List<ToolCall> calls) {}

    Plan plan(String message, Map<String, Object> facts) throws ModelUnavailableException;

    String name();

    class ModelUnavailableException extends Exception {
        private static final long serialVersionUID = 1L;

        public ModelUnavailableException(String message) {
            super(message);
        }
    }
}
