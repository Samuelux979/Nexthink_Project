package com.ragnews.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Needs OpenSearch running: docker compose up -d */
@SpringBootTest(properties = "ingestion.sources-file=../config/sources.yaml")
class OpenSearchRoundTripIT {

    private final String testIndexName = "it-" + UUID.randomUUID();

    @Autowired
    private OpenSearchClient client;

    @AfterEach
    void deleteIndex() throws IOException {
        client.indices().delete(request -> request.index(testIndexName).ignoreUnavailable(true));
    }

    @Test
    void storesAndReadsADocument() throws IOException {
        Article article = new Article("Oil prices rise", "Producers cut output.",
                "https://news.test/1", "Example", Instant.parse("2026-12-22T08:00:00Z"));

        client.index(request -> request.index(testIndexName).id("1").document(article));

        Article storedArticle = client
                .get(request -> request.index(testIndexName).id("1"), Article.class)
                .source();

        assertThat(storedArticle).isEqualTo(article);
    }
}
