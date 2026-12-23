package com.ragnews.ingestion.storage;

import com.ragnews.common.NewsEmbedder;
import com.ragnews.ingestion.model.Article;
import com.ragnews.ingestion.model.IndexedArticle;
import com.ragnews.ingestion.model.RejectedArticle;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.mapping.DynamicMapping;
import org.opensearch.client.opensearch._types.mapping.TypeMapping;
import org.opensearch.client.opensearch.core.BulkRequest;
import org.opensearch.client.opensearch.core.MgetResponse;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.opensearch.client.opensearch.core.mget.MultiGetResponseItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Stores the articles in OpenSearch. The id of each one is the hash of its url, so it is never stored twice. */
@Component
public class ArticleStore {

    private static final Logger log = LoggerFactory.getLogger(ArticleStore.class);
    private static final String MODEL_KEY = "embedding_model";

    private final OpenSearchClient client;
    private final String indexName;

    public ArticleStore(OpenSearchClient client, @Value("${opensearch.index}") String indexName) {
        this.client = client;
        this.indexName = indexName;
    }

    /** Creates the index the first time. Afterwards, checks that its vectors come from the current model. */
    public void prepareIndex() throws IOException {
        if (!client.indices().exists(request -> request.index(indexName)).value()) {
            createIndex();
            return;
        }
        TypeMapping mapping = client.indices().getMapping(request -> request.index(indexName))
                .result().values().iterator().next().mappings();
        JsonData model = mapping.meta().get(MODEL_KEY);
        String modelName = model == null ? "unknown" : model.to(String.class);
        if (!NewsEmbedder.MODEL_NAME.equals(modelName)) {
            throw new IllegalStateException("Index " + indexName + " was created with the embedding model " + modelName
                    + " but the current one is " + NewsEmbedder.MODEL_NAME + ". Use a new index or delete this one");
        }
    }

    /** Leaves out the articles that are already stored with the same data. */
    public List<Article> findNewOrChanged(List<Article> articles) throws IOException {
        if (articles.isEmpty()) {
            return List.of();
        }
        Map<String, Article> articlesById = new LinkedHashMap<>();
        articles.forEach(article -> articlesById.putIfAbsent(createId(article.url()), article));

        Map<String, Article> storedArticles = findStored(List.copyOf(articlesById.keySet()));
        return articlesById.entrySet().stream()
                .filter(entry -> isNewOrChanged(entry.getValue(), storedArticles.get(entry.getKey())))
                .map(Map.Entry::getValue)
                .toList();
    }

    /** Saves all the articles in one request. OpenSearch may reject some of them and accept the rest. */
    public SaveResult save(List<IndexedArticle> articles) throws IOException {
        if (articles.isEmpty()) {
            return new SaveResult(0, 0, List.of());
        }
        BulkRequest.Builder bulkRequest = new BulkRequest.Builder().index(indexName);
        for (IndexedArticle article : articles) {
            bulkRequest.operations(operation -> operation
                    .index(document -> document.id(createId(article.url())).document(article)));
        }
        List<BulkResponseItem> items = client.bulk(bulkRequest.build()).items();

        int created = 0;
        int updated = 0;
        List<RejectedArticle> rejected = new ArrayList<>();
        // The response keeps the order of the request
        for (int i = 0; i < items.size(); i++) {
            BulkResponseItem item = items.get(i);
            if (item.error() != null) {
                RejectedArticle article = reject(articles.get(i), "not stored: " + item.error().reason());
                log.warn("{}: rejected {}", article.source(), article);
                rejected.add(article);
            } else if ("created".equals(item.result())) {
                created++;
            } else {
                updated++;
            }
        }
        return new SaveResult(created, updated, rejected);
    }

    private void createIndex() throws IOException {
        client.indices().create(request -> request
                .index(indexName)
                // A replica could never be assigned with a single node
                .settings(settings -> settings.knn(true).numberOfReplicas(0))
                .mappings(mapping -> mapping
                        .dynamic(DynamicMapping.Strict)
                        .meta(MODEL_KEY, JsonData.of(NewsEmbedder.MODEL_NAME))
                        // The english analyzer matches different forms of a word, such as "price" and "prices"
                        .properties("title", field -> field.text(text -> text.analyzer("english")))
                        .properties("content", field -> field.text(text -> text.analyzer("english")))
                        .properties("url", field -> field.keyword(keyword -> keyword))
                        .properties("source", field -> field.keyword(keyword -> keyword))
                        .properties("timestamp", field -> field.date(date -> date))
                        .properties("sentiment", field -> field.keyword(keyword -> keyword))
                        .properties("embedding", field -> field.knnVector(vector -> vector
                                .dimension(NewsEmbedder.DIMENSION)
                                .method(method -> method.name("hnsw").engine("lucene").spaceType("cosinesimil"))))));
        log.info("Index {} created for the embedding model {}", indexName, NewsEmbedder.MODEL_NAME);
    }

    private Map<String, Article> findStored(List<String> ids) throws IOException {
        MgetResponse<Article> response = client.mget(request -> request
                .index(indexName)
                .ids(ids)
                .sourceIncludes("title", "content", "url", "source", "timestamp"), Article.class);

        Map<String, Article> storedArticles = new HashMap<>();
        for (MultiGetResponseItem<Article> item : response.docs()) {
            if (item.isResult() && item.result().found()) {
                storedArticles.put(item.result().id(), item.result().source());
            }
        }
        return storedArticles;
    }

    /** When two sources publish the same url, the first one keeps it. Otherwise they would overwrite each other. */
    private static boolean isNewOrChanged(Article article, Article storedArticle) {
        if (storedArticle == null) {
            return true;
        }
        return storedArticle.source().equals(article.source()) && !storedArticle.equals(article);
    }

    private static RejectedArticle reject(IndexedArticle article, String reason) {
        return new RejectedArticle(
                article.title(), article.url(), article.source(), article.timestamp().toString(), reason);
    }

    /** The url itself cannot be the id because OpenSearch limits ids to 512 bytes. */
    private static String createId(String url) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
