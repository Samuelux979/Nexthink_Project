package com.ragnews.common;

/** The vectors of the index were created with another embedding model, so they cannot be used. */
public class IncompatibleIndexException extends RuntimeException {

    public IncompatibleIndexException(String message) {
        super(message);
    }
}
