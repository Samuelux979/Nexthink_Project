package com.ragnews.ingestion.fetcher;

/** Response of a source and how many requests failed before getting it. */
public record FetchedNews(String json, int failedRequests) {
}
