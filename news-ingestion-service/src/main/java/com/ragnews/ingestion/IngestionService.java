package com.ragnews.ingestion;

import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.embedding.ArticleEmbedder;
import com.ragnews.ingestion.fetcher.FetchException;
import com.ragnews.ingestion.fetcher.NewsFetcher;
import com.ragnews.ingestion.model.Article;
import com.ragnews.ingestion.model.IndexedArticle;
import com.ragnews.ingestion.parser.ArticleParser;
import com.ragnews.ingestion.parser.ParsedArticles;
import com.ragnews.ingestion.sentiment.SentimentClassifier;
import com.ragnews.ingestion.storage.ArticleStore;
import com.ragnews.ingestion.storage.SaveResult;
import java.io.IOException;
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

    public IngestionService(List<NewsSource> sources, NewsFetcher fetcher, ArticleParser parser,
            SentimentClassifier classifier, ArticleEmbedder embedder, ArticleStore store) {
        this.sources = sources;
        this.fetcher = fetcher;
        this.parser = parser;
        this.classifier = classifier;
        this.embedder = embedder;
        this.store = store;
    }

    public List<SourceResult> ingestAll() {
        return sources.stream().map(this::ingest).toList();
    }

    /**
     * Never throws: a source that fails must not affect the others.
     * Synchronized because a manual run could coincide with a scheduled one.
     */
    public synchronized SourceResult ingest(NewsSource source) {
        log.info("{}: ingestion started", source.name());
        List<String> missingValues = source.missingValues();
        if (!missingValues.isEmpty()) {
            String reason = "No value for " + String.join(", ", missingValues) + ". Is the API key defined?";
            log.warn("{}: skipped. {}", source.name(), reason);
            return SourceResult.skipped(source.name(), reason);
        }
        try {
            // Before fetching, so that no API request is wasted when the articles cannot be stored
            store.prepareIndex();
            String json = fetcher.fetch(source);
            ParsedArticles articles = parser.parse(json, source);

            List<Article> pendingArticles = store.findNewOrChanged(articles.accepted());
            int unchanged = articles.accepted().size() - pendingArticles.size();
            log.debug("{}: {} articles to classify, embed and store, {} already stored",
                    source.name(), pendingArticles.size(), unchanged);
            List<IndexedArticle> indexedArticles = pendingArticles.stream().map(this::analyze).toList();
            SaveResult saved = store.save(indexedArticles);

            SourceResult result = SourceResult.finished(source.name(), unchanged, saved, articles.rejected());
            log.info("{}: ingestion finished, {} fetched: {} created, {} updated, {} unchanged, {} rejected",
                    source.name(), result.fetched(), result.created(), result.updated(), result.unchanged(),
                    result.rejectedArticles().size());
            if (result.status() == SourceResult.Status.FAILED) {
                log.error("{}: ingestion failed. {}", source.name(), result.reason());
            }
            return result;
        } catch (FetchException e) {
            log.error("{}: ingestion failed. {}", source.name(), e.getMessage());
            return SourceResult.failed(source.name(), e.getMessage());
        } catch (IOException e) {
            String reason = "OpenSearch is not available: " + e.getClass().getSimpleName();
            log.error("{}: ingestion failed. {}", source.name(), reason);
            return SourceResult.failed(source.name(), reason);
        } catch (RuntimeException e) {
            log.error("{}: ingestion failed with an unexpected error", source.name(), e);
            return SourceResult.failed(source.name(), e.getMessage());
        }
    }

    private IndexedArticle analyze(Article article) {
        return new IndexedArticle(article, classifier.classify(article.title()), embedder.embed(article));
    }
}
