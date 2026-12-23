package com.ragnews.ingestion;

import java.util.List;

/** What happened with one source. The reason is null when the status is OK. */
public record SourceResult(
        String source, Status status, String reason, int articles, List<RejectedArticle> rejectedArticles) {

    public enum Status { OK, SKIPPED, FAILED }

    static SourceResult ok(String source, int articles, List<RejectedArticle> rejectedArticles) {
        return new SourceResult(source, Status.OK, null, articles, rejectedArticles);
    }

    static SourceResult skipped(String source, String reason) {
        return new SourceResult(source, Status.SKIPPED, reason, 0, List.of());
    }

    static SourceResult failed(String source, String reason) {
        return new SourceResult(source, Status.FAILED, reason, 0, List.of());
    }
}
