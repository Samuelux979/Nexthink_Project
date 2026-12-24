package com.ragnews.search;

import com.ragnews.common.NewsEmbedder;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
class SearchService {

    private static final Logger log = LoggerFactory.getLogger(SearchService.class);

    private final NewsEmbedder embedder;
    private final ArticleSearcher searcher;

    SearchService(NewsEmbedder embedder, ArticleSearcher searcher) {
        this.embedder = embedder;
        this.searcher = searcher;
    }

    SearchResponse search(String query, int page, int size) throws IOException {
        float[] queryVector = embedder.embed(query);
        SearchResponse response = searcher.findSimilar(queryVector, page, size);
        log.debug("\"{}\": page {} has {} of {} results", query, page, response.results().size(), response.total());
        return response;
    }
}
