package com.ftthplanner.common.error;

import org.springframework.http.HttpStatus;

/** Base for expected, client-facing errors. Message is safe to return to the caller. */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
