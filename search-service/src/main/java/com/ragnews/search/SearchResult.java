package com.ragnews.search;

import java.time.Instant;

public record SearchResult(
        String title,
        String content,
        String url,
        String source,
        Instant timestamp,
        String sentiment,
        double score) {
}
