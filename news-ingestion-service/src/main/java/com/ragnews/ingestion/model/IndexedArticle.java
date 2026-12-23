package com.ragnews.ingestion.model;

import java.time.Instant;

/** Article as it is stored in OpenSearch. */
public record IndexedArticle(
        String title, String content, String url, String source, Instant timestamp, float[] embedding) {

    public IndexedArticle(Article article, float[] embedding) {
        this(article.title(), article.content(), article.url(), article.source(), article.timestamp(), embedding);
    }
}
