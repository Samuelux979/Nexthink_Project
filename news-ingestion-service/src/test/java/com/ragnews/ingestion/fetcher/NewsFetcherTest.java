package com.ragnews.ingestion.fetcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ragnews.ingestion.TestSources;
import com.ragnews.ingestion.config.IngestionProperties;
import com.ragnews.ingestion.config.NewsSource;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class NewsFetcherTest {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final NewsFetcher fetcher = new NewsFetcher(builder.build(),
            new IngestionProperties(null, null, null, null, 3, Duration.ofMillis(1)));
    private final NewsSource source =
            TestSources.source("Example", Map.of("X-Api-Key", "secret"), Map.of("q", "oil & gas"));

    @Test
    void sendsHeadersAndEncodedParams() {
        server.expect(requestTo("https://news.test/articles?q=oil%20%26%20gas"))
                .andExpect(header("X-Api-Key", "secret"))
                .andRespond(withSuccess("{\"title\": \"Café\"}", MediaType.APPLICATION_JSON));

        assertThat(fetcher.fetch(source).json()).contains("Café");
    }

    @Test
    void keepsTheParamsWrittenInTheUrl() {
        NewsSource withQuery = new NewsSource("Example", URI.create("https://news.test/articles?q=oil%20price"),
                Map.of(), Map.of("size", "10"), source.schedule(), source.itemsPath(), source.responseMapping());
        server.expect(requestTo("https://news.test/articles?q=oil%20price&size=10"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(fetcher.fetch(withQuery).json()).isEqualTo("{}");
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503})
    void retriesTemporaryErrors(int status) {
        server.expect(times(2), anything()).andRespond(withStatus(HttpStatus.valueOf(status)));
        server.expect(once(), anything()).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(fetcher.fetch(source)).isEqualTo(new FetchedNews("{}", 2));
        server.verify();
    }

    @Test
    void stopsAfterThreeAttempts() {
        server.expect(times(3), anything()).andRespond(withException(new IOException("connection lost")));

        assertThatThrownBy(() -> fetcher.fetch(source))
                .isInstanceOfSatisfying(FetchException.class, e -> assertThat(e.failedRequests()).isEqualTo(3));
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 404})
    void doesNotRetryPermanentErrors(int status) {
        server.expect(once(), anything()).andRespond(withStatus(HttpStatus.valueOf(status)));

        assertThatThrownBy(() -> fetcher.fetch(source)).hasMessage("HTTP " + status);
        server.verify();
    }
}
