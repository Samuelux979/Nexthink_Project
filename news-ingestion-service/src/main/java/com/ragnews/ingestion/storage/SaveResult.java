package com.ragnews.ingestion.storage;

import com.ragnews.ingestion.model.RejectedArticle;
import com.ragnews.ingestion.sentiment.Sentiment;
import java.util.List;
import java.util.Map;

/** The sentiments only include the articles that were created or updated. */
public record SaveResult(
        int created,
        int updated,
        Map<Sentiment, Integer> sentiments,
        List<RejectedArticle> rejected) {

    public int count(Sentiment sentiment) {
        return sentiments.getOrDefault(sentiment, 0);
    }
}
