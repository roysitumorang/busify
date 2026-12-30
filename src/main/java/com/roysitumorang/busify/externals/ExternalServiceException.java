package com.roysitumorang.busify.externals;

/**
 * An outside service failed or refused.
 *
 * @see #isWorthRetrying() whether the same request may work later
 */
public final class ExternalServiceException extends RuntimeException {
    private final int statusCode;

    /** @param statusCode what it answered, or 0 when it didn't answer */
    public ExternalServiceException(int statusCode, String message, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
    }

    public int statusCode() {
        return statusCode;
    }

    /** No answer, too many requests, or trouble on their side. Any other answer stays the same however often we ask. */
    public boolean isWorthRetrying() {
        return statusCode == 0 || statusCode == 429 || statusCode >= 500;
    }
}
