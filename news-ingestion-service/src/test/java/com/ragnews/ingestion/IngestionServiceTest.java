package com.ragnews.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.fetcher.FetchException;
import com.ragnews.ingestion.fetcher.NewsFetcher;
import com.ragnews.ingestion.parser.ArticleParser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IngestionServiceTest {

    private final NewsFetcher fetcher = mock(NewsFetcher.class);

    @Test
    void aFailingOrUnconfiguredSourceDoesNotStopTheOthers() {
        NewsSource withoutKey = TestSources.source("WithoutKey", Map.of("X-Api-Key", ""), Map.of());
        NewsSource failing = TestSources.source("Failing", Map.of(), Map.of());
        NewsSource working = TestSources.source("Working", Map.of(), Map.of());
        when(fetcher.fetch(failing)).thenThrow(new FetchException("HTTP 503"));
        when(fetcher.fetch(working)).thenReturn("{\"data\": {\"items\": []}}");

        IngestionService service =
                new IngestionService(List.of(withoutKey, failing, working), fetcher, new ArticleParser());

        assertThat(service.ingestAll()).containsExactly(
                SourceResult.skipped("WithoutKey", "No value for X-Api-Key. Is the API key defined?"),
                SourceResult.failed("Failing", "HTTP 503"),
                SourceResult.ok("Working", 0, List.of()));
        verify(fetcher, never()).fetch(withoutKey);
    }
}
