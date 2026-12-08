package ai;

/**
 * Custom checked exception thrown by AIHelper when the AI service cannot be used
 * (missing API key, network failure, HTTP error or unreadable response).
 * Callers catch it, show a fallback message and keep the menu running.
 */
public class AIServiceException extends Exception {

    public AIServiceException(String message) {
        super(message);
    }

    public AIServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
