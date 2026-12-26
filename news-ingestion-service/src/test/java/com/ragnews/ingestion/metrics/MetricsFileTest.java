package com.ragnews.ingestion.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.ragnews.ingestion.model.RejectedArticle;
import com.ragnews.ingestion.sentiment.Sentiment;
import com.ragnews.ingestion.storage.SaveResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.json.JsonContent;
import org.springframework.test.json.JsonContentAssert;

class MetricsFileTest {

    private static final Instant TIME = Instant.parse("2026-12-24T07:00:00Z");
    private static final RejectedArticle REJECTED =
            new RejectedArticle("Bad date", "https://news.test/4", "Example", "yesterday", "invalid timestamp");
    private static final SaveResult SAVED =
            new SaveResult(3, 1, Map.of(Sentiment.POSITIVE, 1, Sentiment.NEUTRAL, 3), List.of());
    private static final IngestionRun FINISHED =
            IngestionRun.finished(TIME, "Example", 1, 5, SAVED, List.of(REJECTED));

    @TempDir
    private Path directory;

    @Test
    void keepsEveryRunAndTheTotalsWithTheNamesOfTheAssignment() throws IOException {
        Path file = directory.resolve("new-folder/metrics.json");

        new MetricsFile(file).add(FINISHED);
        // A new object, as after restarting the service
        new MetricsFile(file).add(IngestionRun.failed(TIME, "Other", "HTTP 503", 0, 3));

        assertJson(file).isStrictlyEqualTo("""
                {
                  "total_fetched": 10, "positive_count": 1, "negative_count": 0, "neutral_count": 3,
                  "failed_requests": 4,
                  "runs": [
                    {"started_at": "2026-12-24T07:00:00Z", "source": "Example", "status": "OK", "reason": null,
                     "total_fetched": 10, "positive_count": 1, "negative_count": 0, "neutral_count": 3,
                     "failed_requests": 1, "created": 3, "updated": 1, "unchanged": 5,
                     "rejected": [{"title": "Bad date", "url": "https://news.test/4", "source": "Example",
                                   "timestamp": "yesterday", "reason": "invalid timestamp"}]},
                    {"started_at": "2026-12-24T07:00:00Z", "source": "Other", "status": "FAILED",
                     "reason": "HTTP 503", "total_fetched": 0, "positive_count": 0, "negative_count": 0,
                     "neutral_count": 0, "failed_requests": 3, "created": 0, "updated": 0, "unchanged": 0,
                     "rejected": []}
                  ]
                }
                """);
    }

    @Test
    void isEmptyBeforeTheFirstRun() throws IOException {
        Metrics metrics = new MetricsFile(directory.resolve("metrics.json")).current();

        assertThat(metrics).isEqualTo(new Metrics(0, 0, 0, 0, 0, List.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{\"total_fetched\": 10, \"ru", "{}", "null"})
    void keepsADamagedFileAndStartsANewOne(String damagedContent) throws IOException {
        Path file = Files.writeString(directory.resolve("metrics.json"), damagedContent);

        new MetricsFile(file).add(FINISHED);

        assertThat(Files.readString(file)).contains("\"total_fetched\" : 10");
        try (Stream<Path> files = Files.list(directory)) {
            assertThat(files.filter(path -> path.toString().contains("damaged"))).singleElement()
                    .satisfies(path -> assertThat(path).hasContent(damagedContent));
        }
    }

    @Test
    void savesARunLaterWhenItCannotBeWritten() throws IOException {
        Path folder = Files.createFile(directory.resolve("not-a-folder-yet"));
        MetricsFile metricsFile = new MetricsFile(folder.resolve("metrics.json"));

        assertThatCode(() -> metricsFile.add(FINISHED)).doesNotThrowAnyException();
        assertThat(metricsFile.current().runs()).containsExactly(FINISHED);

        Files.delete(folder);
        metricsFile.add(FINISHED);

        assertThat(Files.readString(folder.resolve("metrics.json"))).contains("\"total_fetched\" : 20");
    }

    private static JsonContentAssert assertJson(Path file) throws IOException {
        return new JsonContentAssert(new JsonContent(Files.readString(file)));
    }
}
