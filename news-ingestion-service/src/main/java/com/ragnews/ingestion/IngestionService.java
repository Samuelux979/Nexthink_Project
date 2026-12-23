package com.ragnews.ingestion;

import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.fetcher.FetchException;
import com.ragnews.ingestion.fetcher.NewsFetcher;
import com.ragnews.ingestion.parser.ArticleParser;
import com.ragnews.ingestion.parser.ParsedArticles;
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

    public IngestionService(List<NewsSource> sources, NewsFetcher fetcher, ArticleParser parser) {
        this.sources = sources;
        this.fetcher = fetcher;
        this.parser = parser;
    }

    public List<SourceResult> ingestAll() {
        return sources.stream().map(this::ingest).toList();
    }

    /** Never throws: a source that fails must not affect the others. */
    public SourceResult ingest(NewsSource source) {
        log.info("{}: ingestion started", source.name());
        List<String> missingValues = source.missingValues();
        if (!missingValues.isEmpty()) {
            String reason = "No value for " + String.join(", ", missingValues) + ". Is the API key defined?";
            log.warn("{}: skipped. {}", source.name(), reason);
            return SourceResult.skipped(source.name(), reason);
        }
        try {
            String json = fetcher.fetch(source);
            ParsedArticles articles = parser.parse(json, source);
            log.info("{}: ingestion finished, {} articles accepted and {} rejected",
                    source.name(), articles.accepted().size(), articles.rejected().size());
            return SourceResult.ok(source.name(), articles.accepted().size(), articles.rejected());
        } catch (FetchException e) {
            log.error("{}: ingestion failed. {}", source.name(), e.getMessage());
            return SourceResult.failed(source.name(), e.getMessage());
        } catch (RuntimeException e) {
            log.error("{}: ingestion failed with an unexpected error", source.name(), e);
            return SourceResult.failed(source.name(), e.getMessage());
        }
    }
}
