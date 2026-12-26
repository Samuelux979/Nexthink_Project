package com.ragnews.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ragnews.common.EmbeddingModelCheck;
import com.ragnews.common.IncompatibleIndexException;
import com.ragnews.common.NewsEmbedder;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.Refresh;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Searches in a real index with the real model. Needs OpenSearch: docker compose up -d opensearch */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class SearchIT {

    private static final String INDEX_NAME = "it-" + UUID.randomUUID();

    @Autowired
    private SearchService searchService;

    @Autowired
    private NewsEmbedder embedder;

    @Autowired
    private OpenSearchClient client;

    @DynamicPropertySource
    static void useTestIndex(DynamicPropertyRegistry registry) {
        registry.add("opensearch.index", () -> INDEX_NAME);
    }

    @AfterEach
    void deleteIndex() throws IOException {
        client.indices().delete(request -> request.index(INDEX_NAME).ignoreUnavailable(true));
    }

    @Test
    void returnsOnlyTheArticlesRelatedToTheQuery() throws IOException {
        createIndex(NewsEmbedder.MODEL_NAME);
        store("Wall Street tumbles as investors dump tech shares");
        store("Museum returns looted bronzes to Nigeria");

        SearchResponse response = searchService.search("stock market falls", 0, 5);

        assertThat(response.total()).isEqualTo(1);
        assertThat(response.results()).singleElement()
                .returns("Wall Street tumbles as investors dump tech shares", SearchResult::title)
                .returns("Example", SearchResult::source)
                .returns(Instant.EPOCH, SearchResult::timestamp)
                .returns(null, SearchResult::sentiment);
    }

    @Test
    void returnsNothingForAQueryWithoutMeaning() throws IOException {
        createIndex(NewsEmbedder.MODEL_NAME);
        store("Wall Street tumbles as investors dump tech shares");

        assertThat(searchService.search("asdfgh qwerty", 0, 5))
                .isEqualTo(new SearchResponse(List.of(), 0, 5, 0));
    }

    @Test
    void splitsTheResultsIntoPagesSortedByScore() throws IOException {
        createIndex(NewsEmbedder.MODEL_NAME);
        store("Oil prices rise");
        store("Oil prices rise again after producers cut output");
        store("Price of oil goes up");

        SearchResponse first = searchService.search("oil prices rise", 0, 2);
        SearchResponse second = searchService.search("oil prices rise", 1, 2);
        SearchResponse farAway = searchService.search("oil prices rise", Integer.MAX_VALUE, 20);

        assertThat(first.results()).hasSize(2).first().returns("Oil prices rise", SearchResult::title);
        assertThat(first.results().get(0).score()).isGreaterThan(first.results().get(1).score());
        assertThat(second.results()).hasSize(1).doesNotContainAnyElementsOf(first.results());
        assertThat(farAway.results()).isEmpty();
        assertThat(List.of(first, second, farAway)).extracting(SearchResponse::total).containsOnly(3L);
    }

    @Test
    void returnsNothingBeforeTheFirstIngestion() throws IOException {
        assertThat(searchService.search("oil", 0, 5).results()).isEmpty();
    }

    @Test
    void doesNotSearchInVectorsOfAnotherModel() throws IOException {
        createIndex("other-model");

        assertThatThrownBy(() -> searchService.search("oil", 0, 5))
                .isInstanceOf(IncompatibleIndexException.class)
                .hasMessageContaining("other-model");
    }

    private void createIndex(String modelName) throws IOException {
        client.indices().create(request -> request
                .index(INDEX_NAME)
                .settings(settings -> settings.knn(true).numberOfReplicas(0))
                .mappings(mapping -> mapping
                        .meta(EmbeddingModelCheck.MODEL_KEY, JsonData.of(modelName))
                        .properties("embedding", field -> field.knnVector(vector -> vector
                                .dimension(NewsEmbedder.DIMENSION)
                                .method(method -> method
                                        .name("hnsw")
                                        .engine("lucene")
                                        .spaceType("cosinesimil"))))));
    }

    private void store(String title) throws IOException {
        Map<String, Object> article = Map.of(
                "title", title,
                "content", "",
                "url", "https://news.test/" + title.length(),
                "source", "Example",
                "timestamp", Instant.EPOCH,
                "embedding", embedder.embed(title));

        client.index(request -> request.index(INDEX_NAME).document(article).refresh(Refresh.True));
    }
}
