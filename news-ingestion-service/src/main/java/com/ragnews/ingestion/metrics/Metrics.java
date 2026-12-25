package com.ragnews.ingestion.metrics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;
import tools.jackson.databind.annotation.JsonNaming;

/** Content of the metrics file: every run and the sum of all of them. */
@JsonNaming(SnakeCaseStrategy.class)
record Metrics(
        int totalFetched,
        int positiveCount,
        int negativeCount,
        int neutralCount,
        int failedRequests,
        List<IngestionRun> runs) {

    /** The totals are always calculated from the runs, so they cannot disagree with them. */
    static Metrics of(List<IngestionRun> runs) {
        return new Metrics(
                sum(runs, IngestionRun::totalFetched),
                sum(runs, IngestionRun::positiveCount),
                sum(runs, IngestionRun::negativeCount),
                sum(runs, IngestionRun::neutralCount),
                sum(runs, IngestionRun::failedRequests),
                runs);
    }

    Metrics with(List<IngestionRun> newRuns) {
        List<IngestionRun> allRuns = new ArrayList<>(runs);
        allRuns.addAll(newRuns);
        return of(allRuns);
    }

    private static int sum(List<IngestionRun> runs, ToIntFunction<IngestionRun> field) {
        return runs.stream().mapToInt(field).sum();
    }
}
