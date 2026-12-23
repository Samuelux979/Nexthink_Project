package com.ragnews.ingestion;

import java.time.Instant;

public record Article(String title, String content, String url, String source, Instant timestamp) {
}
