package com.ragnews.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.embedding.ArticleEmbedder;
import com.ragnews.ingestion.fetcher.FetchException;
import com.ragnews.ingestion.fetcher.FetchedNews;
import com.ragnews.ingestion.fetcher.NewsFetcher;
import com.ragnews.ingestion.metrics.IngestionRun;
import com.ragnews.ingestion.metrics.MetricsFile;
import com.ragnews.ingestion.parser.ArticleParser;
import com.ragnews.ingestion.sentiment.SentimentClassifier;
import com.ragnews.ingestion.storage.ArticleStore;
import com.ragnews.ingestion.storage.SaveResult;
import java.io.IOException;
import java.net.ConnectException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IngestionServiceTest {

    private static final SaveResult NOTHING_SAVED = new SaveResult(0, 0, Map.of(), List.of());

    private final NewsFetcher fetcher = mock(NewsFetcher.class);
    private final ArticleStore store = mock(ArticleStore.class);
    private final MetricsFile metricsFile = mock(MetricsFile.class);

    @Test
    void aFailingOrUnconfiguredSourceDoesNotStopTheOthers() throws IOException {
        NewsSource withoutKey = TestSources.source("WithoutKey", Map.of("X-Api-Key", ""), Map.of());
        NewsSource failing = TestSources.source("Failing", Map.of(), Map.of());
        NewsSource working = TestSources.source("Working", Map.of(), Map.of());

        when(fetcher.fetch(failing)).thenThrow(new FetchException("HTTP 503", 3));
        when(fetcher.fetch(working)).thenReturn(new FetchedNews("{\"data\": {\"items\": []}}", 1));
        when(store.save(List.of())).thenReturn(NOTHING_SAVED);

        List<IngestionRun> runs = createService(withoutKey, failing, working).ingestAll();

        assertThat(runs).usingRecursiveFieldByFieldElementComparatorIgnoringFields("startedAt").containsExactly(
                IngestionRun.skipped(null, "WithoutKey", "No value for X-Api-Key. Is the API key defined?"),
                IngestionRun.failed(null, "Failing", "HTTP 503", 0, 3),
                IngestionRun.finished(null, "Working", 1, 0, NOTHING_SAVED, List.of()));
        runs.forEach(run -> verify(metricsFile).add(run));
        verify(fetcher, never()).fetch(withoutKey);
    }

    @Test
    void doesNotCallTheApiWhenOpenSearchIsNotAvailable() throws IOException {
        NewsSource source = TestSources.source("Example", Map.of(), Map.of());
        doThrow(new ConnectException()).when(store).prepareIndex();

        assertThat(createService(source).ingest(source))
                .returns(IngestionRun.Status.FAILED, IngestionRun::status)
                .returns("OpenSearch is not available: ConnectException", IngestionRun::reason);
        verify(fetcher, never()).fetch(source);
    }

    @Test
    void countsTheArticlesFetchedEvenIfTheyCannotBeStored() throws IOException {
        NewsSource source = TestSources.source("Example", Map.of(), Map.of());
        when(fetcher.fetch(source)).thenReturn(new FetchedNews("{\"data\": {\"items\": [{}, {}]}}", 0));
        when(store.findNewOrChanged(List.of())).thenThrow(new ConnectException());

        assertThat(createService(source).ingest(source))
                .returns(IngestionRun.Status.FAILED, IngestionRun::status)
                .returns(2, IngestionRun::totalFetched);
    }

    private IngestionService createService(NewsSource... sources) {
        return new IngestionService(
                List.of(sources),
                fetcher,
                new ArticleParser(),
                mock(SentimentClassifier.class),
                mock(ArticleEmbedder.class),
                store,
                metricsFile);
    }
}
