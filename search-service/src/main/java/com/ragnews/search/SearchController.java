package com.ragnews.search;

import com.ragnews.common.IncompatibleIndexException;
import java.io.IOException;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class SearchController {

    private static final Logger log = LoggerFactory.getLogger(SearchController.class);
    private static final int MAX_QUERY_LENGTH = 200;
    private static final int MAX_PAGE_SIZE = 20;

    private final SearchService searchService;

    SearchController(SearchService searchService) {
        this.searchService = searchService;
    }

    @GetMapping("/search")
    SearchResponse search(
            @RequestParam String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "5") int size) {
        String query = q.replaceAll("[\\s\\p{Cntrl}]+", " ").strip();

        require(query.codePoints().anyMatch(Character::isLetterOrDigit), "q must contain letters or numbers");
        require(query.length() <= MAX_QUERY_LENGTH, "q must have at most " + MAX_QUERY_LENGTH + " characters");
        require(page >= 0, "page must be 0 or greater");
        require(size >= 1 && size <= MAX_PAGE_SIZE, "size must be between 1 and " + MAX_PAGE_SIZE);

        try {
            return searchService.search(query, page, size);
        } catch (IOException | OpenSearchException | IncompatibleIndexException e) {
            // The cause is only logged, because the user of the API cannot do anything about it
            log.error("Search failed. {}", e.toString());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "The search is not available at the moment");
        }
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }
}
