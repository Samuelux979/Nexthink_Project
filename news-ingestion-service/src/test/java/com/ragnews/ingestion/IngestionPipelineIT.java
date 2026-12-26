package com.ragnews.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.ragnews.common.NewsEmbedder;
import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.fetcher.FetchedNews;
import com.ragnews.ingestion.fetcher.NewsFetcher;
import com.ragnews.ingestion.metrics.IngestionRun;
import com.ragnews.ingestion.model.Article;
import com.ragnews.ingestion.model.IndexedArticle;
import com.ragnews.ingestion.model.RejectedArticle;
import com.ragnews.ingestion.sentiment.Sentiment;
import com.ragnews.ingestion.storage.ArticleStore;
import com.ragnews.ingestion.storage.SaveResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.FieldValue;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.context.WebApplicationContext;

/** Runs the whole ingestion except the call to the news API. Needs OpenSearch: docker compose up -d opensearch */
@SpringBootTest(properties = {
        "ingestion.sources-file=../config/sources.yaml",
        "ingestion.sentiment-examples-file=../config/sentiment-examples.yaml"
})
class IngestionPipelineIT {

    private static final String INDEX_NAME = "it-" + UUID.randomUUID();
    private static final String OIL = article("Oil prices rise", "Producers cut their output.", "1");
    private static final String FOOTBALL = article("Local team wins the cup", "Fans celebrate the title.", "2");

    @TempDir
    private static Path directory;

    @MockitoBean
    private NewsFetcher fetcher;

    @Autowired
    private IngestionService ingestionService;

    @Autowired
    private ArticleStore store;

    @Autowired
    private NewsEmbedder newsEmbedder;

    @Autowired
    private OpenSearchClient client;

    private final NewsSource source = TestSources.source("Example", Map.of(), Map.of());

    @DynamicPropertySource
    static void useTestIndex(DynamicPropertyRegistry registry) {
        registry.add("opensearch.index", () -> INDEX_NAME);
        registry.add("ingestion.metrics-file", () -> directory.resolve("metrics.json").toString());
    }

    @AfterEach
    void deleteIndex() throws IOException {
        client.indices().delete(request -> request.index(INDEX_NAME).ignoreUnavailable(true));
    }

    @Test
    void storesOnlyNewAndChangedArticles() throws IOException {
        IngestionRun firstRun = ingest(OIL);
        IngestionRun sameArticles = ingest(OIL, OIL);
        IngestionRun oneNew = ingest(OIL, FOOTBALL);
        IngestionRun oneChanged = ingest(OIL.replace("rise", "fall"), FOOTBALL);

        assertThat(firstRun).returns(1, IngestionRun::created);
        assertThat(sameArticles).returns(0, IngestionRun::created).returns(2, IngestionRun::unchanged);
        assertThat(oneNew).returns(1, IngestionRun::created).returns(1, IngestionRun::unchanged);
        assertThat(oneChanged).returns(1, IngestionRun::updated).returns(1, IngestionRun::unchanged);
        assertThat(client.count(request -> request.index(INDEX_NAME)).count()).isEqualTo(2);
    }

    @Test
    void theFirstSourceKeepsAnArticlePublishedByTwo() throws IOException {
        ingest(OIL);

        IngestionRun otherSource = ingest(TestSources.source("Other", Map.of(), Map.of()), OIL.replace("rise", "fall"));

        assertThat(otherSource).returns(0, IngestionRun::updated).returns(1, IngestionRun::unchanged);
    }

    @Test
    void findsArticlesByMeaning() throws IOException {
        ingest(OIL, FOOTBALL);

        List<Float> queryVector = toList(newsEmbedder.embed("energy market"));
        IndexedArticle bestMatch = client.search(request -> request
                        .index(INDEX_NAME)
                        .query(query -> query.knn(knn -> knn.field("embedding").vector(queryVector).k(1))),
                IndexedArticle.class).hits().hits().getFirst().source();

        assertThat(bestMatch.title()).isEqualTo("Oil prices rise");
    }

    @Test
    void servesTheDashboardAndItsData(WebApplicationContext context) throws IOException {
        ingest(OIL);
        MockMvcTester mvc = MockMvcTester.from(context);

        assertThat(mvc.get().uri("/")).hasStatusOk().hasForwardedUrl("index.html");
        assertThat(mvc.get().uri("/metrics"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.runs[-1].total_fetched")
                .isEqualTo(1);
    }

    @Test
    void storesAndCountsTheSentimentOfNewArticles() throws IOException {
        String crash = article("Dozens injured after a train crash", "", "3");

        IngestionRun firstRun = ingest(crash);
        IngestionRun sameArticle = ingest(crash);

        long negative = client.count(request -> request.index(INDEX_NAME)
                .query(query -> query.term(term -> term.field("sentiment").value(FieldValue.of("negative"))))).count();

        assertThat(negative).isEqualTo(1);
        assertThat(firstRun).returns(1, IngestionRun::negativeCount);
        assertThat(sameArticle).returns(0, IngestionRun::negativeCount).returns(1, IngestionRun::totalFetched);
        assertThat(Files.readString(directory.resolve("metrics.json"))).contains("\"negative_count\" : 1");
    }

    @Test
    void rejectsOnlyTheArticlesThatOpenSearchDoesNotAccept() throws IOException {
        store.prepareIndex();
        Article article = new Article("Title", "", "https://news.test/1", "Example", Instant.EPOCH);
        Article wrong = new Article("Wrong vector", "", "https://news.test/2", "Example", Instant.EPOCH);

        SaveResult result = store.save(List.of(
                new IndexedArticle(article, Sentiment.NEUTRAL, newsEmbedder.embed("Title")),
                new IndexedArticle(wrong, Sentiment.NEUTRAL, new float[3])));

        assertThat(result.created()).isEqualTo(1);
        assertThat(result.rejected()).singleElement().returns("Wrong vector", RejectedArticle::title);
    }

    @Test
    void failsWhenAllTheArticlesAreRejected() throws IOException {
        IngestionRun result = ingest(OIL.replace("2026-12-22T08:00:00Z", "yesterday"));

        assertThat(result.status()).isEqualTo(IngestionRun.Status.FAILED);
        assertThat(result.reason()).isEqualTo("All the articles were rejected");
    }

    @Test
    void simultaneousRunsStoreEachArticleOnce() throws IOException {
        when(fetcher.fetch(any())).thenReturn(new FetchedNews("{\"data\": {\"items\": [" + OIL + "]}}", 0));

        List<IngestionRun> results = Stream.of(1, 2)
                .map(run -> CompletableFuture.supplyAsync(() -> ingestionService.ingest(source)))
                .toList().stream()
                .map(CompletableFuture::join)
                .toList();

        assertThat(results).extracting(IngestionRun::status).containsOnly(IngestionRun.Status.OK);
        assertThat(results).extracting(IngestionRun::created).containsExactlyInAnyOrder(1, 0);
    }

    @Test
    void doesNotMixVectorsOfDifferentModels() throws IOException {
        client.indices().create(request -> request.index(INDEX_NAME)
                .mappings(mapping -> mapping.meta("embedding_model", JsonData.of("other-model"))));

        assertThatThrownBy(() -> store.prepareIndex()).hasMessageContaining("other-model");
    }

    @Test
    void doesNotUseAnIndexCreatedByAnotherProgram() throws IOException {
        client.indices().create(request -> request.index(INDEX_NAME));

        assertThatThrownBy(() -> store.prepareIndex()).hasMessageContaining("unknown");
    }

    private IngestionRun ingest(String... articles) throws IOException {
        return ingest(source, articles);
    }

    private IngestionRun ingest(NewsSource source, String... articles) throws IOException {
        when(fetcher.fetch(any()))
                .thenReturn(new FetchedNews("{\"data\": {\"items\": [" + String.join(",", articles) + "]}}", 0));
        IngestionRun result = ingestionService.ingest(source);

        // OpenSearch takes up to a second to make new documents searchable
        client.indices().refresh(request -> request.index(INDEX_NAME));
        return result;
    }

    private static List<Float> toList(float[] vector) {
        List<Float> values = new ArrayList<>();
        for (float value : vector) {
            values.add(value);
        }
        return values;
    }

    private static String article(String title, String content, String id) {
        return """
                {
                  "headline": "%s",
                  "body": "%s",
                  "links": {"web": "https://news.test/%s"},
                  "date": "2026-12-22T08:00:00Z"
                }
                """.formatted(title, content, id);
    }
}
