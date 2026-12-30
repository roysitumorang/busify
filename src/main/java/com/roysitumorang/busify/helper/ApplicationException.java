package com.roysitumorang.busify.helper;

/**
 * An error whose message is meant for the person calling the API. Every other exception is unexpected: it is logged,
 * and the caller only sees "something went wrong".
 */
public final class ApplicationException extends RuntimeException {
    private final int statusCode;

    private ApplicationException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    /** 400: the request can't be read, a field is missing or has a wrong value. */
    public static ApplicationException invalidRequest(String message) {
        return new ApplicationException(400, message);
    }

    /** 401: not signed in. */
    public static ApplicationException notSignedIn(String message) {
        return new ApplicationException(401, message);
    }

    /** 403: signed in, but this role may not do it. */
    public static ApplicationException forbidden(String message) {
        return new ApplicationException(403, message);
    }

    /** 404: {@code what} doesn't exist, for example "bus". */
    public static ApplicationException notFound(String what) {
        return new ApplicationException(404, what + " not found");
    }

    /** 422: the request is readable, but breaks a business rule of docs/specs. */
    public static ApplicationException ruleBroken(String message) {
        return new ApplicationException(422, message);
    }

    /** 502: an outside service, such as the payment gateway, failed or refused. */
    public static ApplicationException serviceFailed(String message) {
        return new ApplicationException(502, message);
    }

    public int statusCode() {
        return statusCode;
    }
}
