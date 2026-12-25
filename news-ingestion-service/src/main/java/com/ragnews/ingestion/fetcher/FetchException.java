package com.ragnews.ingestion.fetcher;

public class FetchException extends RuntimeException {

    private final int failedRequests;

    public FetchException(String message, int failedRequests) {
        super(message);
        this.failedRequests = failedRequests;
    }

    public int failedRequests() {
        return failedRequests;
    }
}
