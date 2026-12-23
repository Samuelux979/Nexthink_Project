package com.ragnews.ingestion.model;

/** An article that was received but cannot be used. The timestamp is kept as it came, since it may be invalid. */
public record RejectedArticle(String title, String url, String source, String timestamp, String reason) {
}
