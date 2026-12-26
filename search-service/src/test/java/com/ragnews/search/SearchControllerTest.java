package com.ragnews.search;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.ConnectException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SearchController.class)
class SearchControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SearchService searchService;

    @Test
    void returnsTheResultsAsInTheAssignment() throws Exception {
        SearchResult result = new SearchResult("Oil prices rise", "Producers cut their output.",
                "https://news.test/1", "Example", Instant.parse("2026-12-22T08:00:00Z"), "negative", 0.9);
        when(searchService.search("oil prices", 0, 5)).thenReturn(new SearchResponse(List.of(result), 0, 5, 1));

        mvc.perform(get("/search").param("q", " oil\nprices "))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"results": [{"title": "Oil prices rise", "content": "Producers cut their output.",
                          "url": "https://news.test/1", "source": "Example", "timestamp": "2026-12-22T08:00:00Z",
                          "sentiment": "negative", "score": 0.9}],
                         "page": 0, "size": 5, "total": 1}
                        """));
    }

    @Test
    void usesTheRequestedPage() throws Exception {
        mvc.perform(get("/search").param("q", "oil").param("page", "2").param("size", "20"))
                .andExpect(status().isOk());

        verify(searchService).search("oil", 2, 20);
    }

    @ParameterizedTest
    @CsvSource({
            "/search, 'q'",
            "/search?q=%20, q must contain letters or numbers",
            "/search?q=%E2%80%8B, q must contain letters or numbers",
            "/search?q=oil&page=-1, page must be 0 or greater",
            "/search?q=oil&size=0, size must be between 1 and 20",
            "/search?q=oil&size=21, size must be between 1 and 20",
            "/search?q=oil&page=two, page"
    })
    void explainsWhatIsWrongInTheRequest(String url, String expectedDetail) throws Exception {
        mvc.perform(get(URI.create(url)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString(expectedDetail)));
    }

    @Test
    void rejectsQueriesThatAreTooLong() throws Exception {
        mvc.perform(get("/search").param("q", "a".repeat(200)))
                .andExpect(status().isOk());

        mvc.perform(get("/search").param("q", "a".repeat(201)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("at most 200 characters")));
    }

    @Test
    void answersThatItIsNotAvailableWithoutShowingTheCause() throws Exception {
        when(searchService.search(any(), anyInt(), anyInt())).thenThrow(new ConnectException("localhost:9200"));

        mvc.perform(get("/search").param("q", "oil"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(not(containsString("9200"))));
    }
}
