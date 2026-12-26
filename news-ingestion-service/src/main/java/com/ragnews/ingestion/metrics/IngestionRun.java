package com.ragnews.ingestion.metrics;

import com.ragnews.ingestion.model.RejectedArticle;
import com.ragnews.ingestion.sentiment.Sentiment;
import com.ragnews.ingestion.storage.SaveResult;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * What happened in one ingestion of one source. The sentiment counts only include the articles created or
 * updated, so an article received every day is counted once. The reason explains why the status is not OK.
 */
@JsonNaming(SnakeCaseStrategy.class)
public record IngestionRun(
        Instant startedAt,
        String source,
        Status status,
        String reason,
        int totalFetched,
        int positiveCount,
        int negativeCount,
        int neutralCount,
        int failedRequests,
        int created,
        int updated,
        int unchanged,
        List<RejectedArticle> rejected) {

    public enum Status { OK, SKIPPED, FAILED }

    /** When every article is rejected something is wrong with the source, so it does not count as OK. */
    public static IngestionRun finished(
            Instant startedAt,
            String source,
            int failedRequests,
            int unchanged,
            SaveResult saved,
            List<RejectedArticle> rejectedByParser) {
        List<RejectedArticle> rejected = new ArrayList<>(rejectedByParser);
        rejected.addAll(saved.rejected());

        int fetched = saved.created() + saved.updated() + unchanged + rejected.size();
        boolean allRejected = !rejected.isEmpty() && rejected.size() == fetched;

        return new IngestionRun(
                startedAt,
                source,
                allRejected ? Status.FAILED : Status.OK,
                allRejected ? "All the articles were rejected" : null,
                fetched,
                saved.count(Sentiment.POSITIVE),
                saved.count(Sentiment.NEGATIVE),
                saved.count(Sentiment.NEUTRAL),
                failedRequests,
                saved.created(),
                saved.updated(),
                unchanged,
                rejected);
    }

    public static IngestionRun skipped(Instant startedAt, String source, String reason) {
        return withoutArticles(startedAt, source, Status.SKIPPED, reason, 0, 0);
    }

    /** The articles may have been fetched before the failure, but none of them counts as stored. */
    public static IngestionRun failed(
            Instant startedAt, String source, String reason, int totalFetched, int failedRequests) {
        return withoutArticles(startedAt, source, Status.FAILED, reason, totalFetched, failedRequests);
    }

    private static IngestionRun withoutArticles(
            Instant startedAt, String source, Status status, String reason, int totalFetched, int failedRequests) {
        return new IngestionRun(
                startedAt, source, status, reason, totalFetched, 0, 0, 0, failedRequests, 0, 0, 0, List.of());
    }
}
