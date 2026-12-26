package com.ragnews.ingestion;

import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.embedding.ArticleEmbedder;
import com.ragnews.ingestion.fetcher.FetchException;
import com.ragnews.ingestion.fetcher.FetchedNews;
import com.ragnews.ingestion.fetcher.NewsFetcher;
import com.ragnews.ingestion.metrics.IngestionRun;
import com.ragnews.ingestion.metrics.MetricsFile;
import com.ragnews.ingestion.model.Article;
import com.ragnews.ingestion.model.IndexedArticle;
import com.ragnews.ingestion.parser.ArticleParser;
import com.ragnews.ingestion.parser.ParsedArticles;
import com.ragnews.ingestion.sentiment.Sentiment;
import com.ragnews.ingestion.sentiment.SentimentClassifier;
import com.ragnews.ingestion.storage.ArticleStore;
import com.ragnews.ingestion.storage.SaveResult;
import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class IngestionService {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final List<NewsSource> sources;
    private final NewsFetcher fetcher;
    private final ArticleParser parser;
    private final SentimentClassifier classifier;
    private final ArticleEmbedder embedder;
    private final ArticleStore store;
    private final MetricsFile metricsFile;

    public IngestionService(
            List<NewsSource> sources,
            NewsFetcher fetcher,
            ArticleParser parser,
            SentimentClassifier classifier,
            ArticleEmbedder embedder,
            ArticleStore store,
            MetricsFile metricsFile) {
        this.sources = sources;
        this.fetcher = fetcher;
        this.parser = parser;
        this.classifier = classifier;
        this.embedder = embedder;
        this.store = store;
        this.metricsFile = metricsFile;
    }

    public List<IngestionRun> ingestAll() {
        return sources.stream().map(this::ingest).toList();
    }

    /**
     * Never throws: a source that fails must not affect the others.
     * Synchronized because a manual run could coincide with a scheduled one.
     */
    public synchronized IngestionRun ingest(NewsSource source) {
        Instant startedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        IngestionRun run = run(source, startedAt);
        metricsFile.add(run);
        return run;
    }

    private IngestionRun run(NewsSource source, Instant startedAt) {
        log.info("{}: ingestion started", source.name());

        List<String> missingValues = source.missingValues();
        if (!missingValues.isEmpty()) {
            String reason = "No value for " + String.join(", ", missingValues) + ". Is the API key defined?";
            log.warn("{}: skipped. {}", source.name(), reason);
            return IngestionRun.skipped(startedAt, source.name(), reason);
        }

        int fetched = 0;
        int failedRequests = 0;
        try {
            // Before fetching, so that no API request is wasted when the articles cannot be stored
            store.prepareIndex();

            FetchedNews news = fetcher.fetch(source);
            failedRequests = news.failedRequests();

            ParsedArticles articles = parser.parse(news.json(), source);
            fetched = articles.accepted().size() + articles.rejected().size();

            List<Article> pendingArticles = store.findNewOrChanged(articles.accepted());
            int unchanged = articles.accepted().size() - pendingArticles.size();
            log.debug("{}: {} articles to classify, embed and store, {} already stored",
                    source.name(), pendingArticles.size(), unchanged);

            List<IndexedArticle> indexedArticles = pendingArticles.stream().map(this::analyze).toList();
            SaveResult saved = store.save(indexedArticles);

            IngestionRun result = IngestionRun.finished(
                    startedAt, source.name(), failedRequests, unchanged, saved, articles.rejected());
            logResult(result);
            return result;
        } catch (FetchException e) {
            log.error("{}: ingestion failed. {}", source.name(), e.getMessage());
            return IngestionRun.failed(startedAt, source.name(), e.getMessage(), fetched, e.failedRequests());
        } catch (IOException e) {
            String reason = "OpenSearch is not available: " + e.getClass().getSimpleName();
            log.error("{}: ingestion failed. {}", source.name(), reason);
            return IngestionRun.failed(startedAt, source.name(), reason, fetched, failedRequests);
        } catch (RuntimeException e) {
            log.error("{}: ingestion failed with an unexpected error", source.name(), e);
            return IngestionRun.failed(startedAt, source.name(), e.getMessage(), fetched, failedRequests);
        }
    }

    private IndexedArticle analyze(Article article) {
        Sentiment sentiment = classifier.classify(article.title());
        float[] embedding = embedder.embed(article);
        return new IndexedArticle(article, sentiment, embedding);
    }

    private static void logResult(IngestionRun run) {
        log.info("{}: ingestion finished, {} fetched: {} created, {} updated, {} unchanged, {} rejected",
                run.source(), run.totalFetched(), run.created(), run.updated(), run.unchanged(),
                run.rejected().size());

        if (run.status() == IngestionRun.Status.FAILED) {
            log.error("{}: ingestion failed. {}", run.source(), run.reason());
        }
    }
}
