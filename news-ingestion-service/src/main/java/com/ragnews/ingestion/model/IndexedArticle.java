package com.ragnews.ingestion.model;

import com.ragnews.ingestion.sentiment.Sentiment;
import java.time.Instant;

/** Article as it is stored in OpenSearch. */
public record IndexedArticle(
        String title,
        String content,
        String url,
        String source,
        Instant timestamp,
        Sentiment sentiment,
        float[] embedding) {

    public IndexedArticle(Article article, Sentiment sentiment, float[] embedding) {
        this(
                article.title(),
                article.content(),
                article.url(),
                article.source(),
                article.timestamp(),
                sentiment,
                embedding);
    }
}
