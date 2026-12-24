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
import com.ragnews.ingestion.fetcher.NewsFetcher;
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

    private static final SaveResult NOTHING_SAVED = new SaveResult(0, 0, List.of());

    private final NewsFetcher fetcher = mock(NewsFetcher.class);
    private final ArticleStore store = mock(ArticleStore.class);

    @Test
    void aFailingOrUnconfiguredSourceDoesNotStopTheOthers() throws IOException {
        NewsSource withoutKey = TestSources.source("WithoutKey", Map.of("X-Api-Key", ""), Map.of());
        NewsSource failing = TestSources.source("Failing", Map.of(), Map.of());
        NewsSource working = TestSources.source("Working", Map.of(), Map.of());
        when(fetcher.fetch(failing)).thenThrow(new FetchException("HTTP 503"));
        when(fetcher.fetch(working)).thenReturn("{\"data\": {\"items\": []}}");

        when(store.save(List.of())).thenReturn(NOTHING_SAVED);

        assertThat(createService(withoutKey, failing, working).ingestAll()).containsExactly(
                SourceResult.skipped("WithoutKey", "No value for X-Api-Key. Is the API key defined?"),
                SourceResult.failed("Failing", "HTTP 503"),
                SourceResult.finished("Working", 0, NOTHING_SAVED, List.of()));
        verify(fetcher, never()).fetch(withoutKey);
    }

    @Test
    void doesNotCallTheApiWhenOpenSearchIsNotAvailable() throws IOException {
        NewsSource source = TestSources.source("Example", Map.of(), Map.of());
        doThrow(new ConnectException()).when(store).prepareIndex();

        assertThat(createService(source).ingest(source))
                .isEqualTo(SourceResult.failed("Example", "OpenSearch is not available: ConnectException"));
        verify(fetcher, never()).fetch(source);
    }

    private IngestionService createService(NewsSource... sources) {
        return new IngestionService(
                List.of(sources), fetcher, new ArticleParser(),
                mock(SentimentClassifier.class), mock(ArticleEmbedder.class), store);
    }
}
