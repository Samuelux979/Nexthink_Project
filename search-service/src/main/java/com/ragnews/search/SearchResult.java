package com.ragnews.search;

import java.time.Instant;

/** The sentiment is null when the article could not be classified. */
public record SearchResult(
        String title, String content, String url, String source, Instant timestamp, String sentiment, double score) {
}
