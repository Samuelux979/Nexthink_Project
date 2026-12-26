package com.ragnews.search;

import com.ragnews.common.EmbeddingModelCheck;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch.core.search.Hit;
import org.opensearch.client.opensearch.core.search.HitsMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Finds the articles whose vectors are closest to the one of the query. */
@Component
class ArticleSearcher {

    private static final Logger log = LoggerFactory.getLogger(ArticleSearcher.class);
    private static final int MAX_RESULTS = 50;

    private final OpenSearchClient client;
    private final String indexName;
    private final double minScore;

    ArticleSearcher(
            OpenSearchClient client,
            @Value("${opensearch.index}") String indexName,
            @Value("${search.min-score}") double minScore) {
        if (!(minScore >= 0 && minScore <= 1)) {
            throw new IllegalArgumentException("search.min-score must be between 0 and 1, but it is " + minScore);
        }

        this.client = client;
        this.indexName = indexName;
        this.minScore = minScore;
    }

    SearchResponse findSimilar(float[] queryVector, int page, int size) throws IOException {
        try {
            EmbeddingModelCheck.requireCurrentModel(client, indexName);

            HitsMetadata<StoredArticle> hits = searchIndex(queryVector, page, size);
            List<SearchResult> results = hits.hits().stream().map(ArticleSearcher::toResult).toList();
            return new SearchResponse(results, page, size, hits.total().value());
        } catch (OpenSearchException e) {
            if (!"index_not_found_exception".equals(e.error().type())) {
                throw e;
            }

            log.warn("Index {} does not exist yet. Has any ingestion been run?", indexName);
            return new SearchResponse(List.of(), page, size, 0);
        }
    }

    private HitsMetadata<StoredArticle> searchIndex(float[] queryVector, int page, int size) throws IOException {
        // Any page after the last result is empty. The limit also avoids an overflow with huge page numbers
        int from = (int) Math.min((long) page * size, MAX_RESULTS);
        List<Float> vector = toList(queryVector);

        return client.search(request -> request
                        .index(indexName)
                        .query(query -> query.knn(knn -> knn.field("embedding").vector(vector).k(MAX_RESULTS)))
                        // k-NN always returns the closest articles, even if they have nothing to do with the query
                        .minScore(minScore)
                        .from(from)
                        .size(size)
                        .source(source -> source.filter(filter -> filter.excludes("embedding"))),
                StoredArticle.class).hits();
    }

    private static SearchResult toResult(Hit<StoredArticle> hit) {
        StoredArticle article = hit.source();
        return new SearchResult(
                article.title(),
                article.content(),
                article.url(),
                article.source(),
                article.timestamp(),
                article.sentiment(),
                hit.score());
    }

    private static List<Float> toList(float[] vector) {
        List<Float> values = new ArrayList<>(vector.length);
        for (float value : vector) {
            values.add(value);
        }
        return values;
    }

    private record StoredArticle(
            String title,
            String content,
            String url,
            String source,
            Instant timestamp,
            String sentiment) {
    }
}
