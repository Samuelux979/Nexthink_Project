package com.ragnews.ingestion;

import com.ragnews.ingestion.model.RejectedArticle;
import com.ragnews.ingestion.storage.SaveResult;
import java.util.ArrayList;
import java.util.List;

/** What happened with one source. The reason explains why the status is not OK. */
public record SourceResult(
        String source,
        Status status,
        String reason,
        int fetched,
        int created,
        int updated,
        int unchanged,
        List<RejectedArticle> rejectedArticles) {

    public enum Status { OK, SKIPPED, FAILED }

    /** When every article is rejected something is wrong with the source, so it does not count as OK. */
    static SourceResult finished(String source, int unchanged, SaveResult saved, List<RejectedArticle> rejectedByParser) {
        List<RejectedArticle> rejected = new ArrayList<>(rejectedByParser);
        rejected.addAll(saved.rejected());
        int fetched = saved.created() + saved.updated() + unchanged + rejected.size();
        boolean allRejected = !rejected.isEmpty() && rejected.size() == fetched;
        return new SourceResult(
                source,
                allRejected ? Status.FAILED : Status.OK,
                allRejected ? "All the articles were rejected" : null,
                fetched, saved.created(), saved.updated(), unchanged, rejected);
    }

    static SourceResult skipped(String source, String reason) {
        return new SourceResult(source, Status.SKIPPED, reason, 0, 0, 0, 0, List.of());
    }

    static SourceResult failed(String source, String reason) {
        return new SourceResult(source, Status.FAILED, reason, 0, 0, 0, 0, List.of());
    }
}
