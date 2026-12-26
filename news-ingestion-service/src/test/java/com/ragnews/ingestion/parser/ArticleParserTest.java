package com.ragnews.ingestion.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ragnews.ingestion.TestSources;
import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.model.Article;
import com.ragnews.ingestion.model.RejectedArticle;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ArticleParserTest {

    private final NewsSource source = TestSources.source("Example", Map.of(), Map.of());
    private final ArticleParser parser = new ArticleParser();

    @Test
    void mapsAndNormalizesTheFields() {
        String json = """
                {"data": {"items": [{
                  "headline": " Oil prices  rise ", "body": "\\nProducers cut\\toutput.",
                  "links": {"web": "https://news.test/1"}, "date": "2026-12-22T09:00:00+01:00"
                }]}}
                """;

        assertThat(parser.parse(json, source).accepted()).containsExactly(new Article(
                "Oil prices rise",
                "Producers cut output.",
                "https://news.test/1",
                "Example",
                Instant.parse("2026-12-22T08:00:00Z")));
    }

    @Test
    void rejectsIncompleteArticlesWithAReasonButAllowsEmptyContent() {
        String json = """
                {"data": {"items": [
                  {"headline": "No content", "links": {"web": "https://news.test/1"}, "date": "2026-12-22T08:00:00Z"},
                  {"headline": null, "links": {"web": "https://news.test/2"}, "date": "2026-12-22T08:00:00Z"},
                  {"headline": "No url", "date": "2026-12-22T08:00:00Z"},
                  {"headline": "Bad date", "links": {"web": "https://news.test/4"}, "date": "yesterday"},
                  {"body": "Only content"},
                  {"headline": "\\u200b", "links": {"web": "https://news.test/6"}, "date": "2026-12-22T08:00:00Z"}
                ]}}
                """;

        ParsedArticles articles = parser.parse(json, source);

        assertThat(articles.accepted()).extracting(Article::title).containsExactly("No content");
        assertThat(articles.rejected()).containsExactly(
                new RejectedArticle("", "https://news.test/2", "Example", "2026-12-22T08:00:00Z", "missing title"),
                new RejectedArticle("No url", "", "Example", "2026-12-22T08:00:00Z", "missing url"),
                new RejectedArticle("Bad date", "https://news.test/4", "Example", "yesterday", "invalid timestamp"),
                new RejectedArticle("", "", "Example", "", "missing title, missing url, missing timestamp"),
                new RejectedArticle(
                        "\u200b", "https://news.test/6", "Example", "2026-12-22T08:00:00Z", "missing title"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            dd/MM/yyyy HH:mm           | 22/12/2026 08:00                | 2026-12-22T08:00:00Z
            yyyy-MM-dd HH:mm:ss XXX    | 2026-12-22 08:00:00 +01:00      | 2026-12-22T07:00:00Z
            EEE, dd MMM yyyy HH:mm:ss Z | Tue, 22 Dec 2026 08:00:00 +0100 | 2026-12-22T07:00:00Z
            EEE, dd MMM yyyy HH:mm:ss z | Tue, 22 Dec 2026 08:00:00 GMT   | 2026-12-22T08:00:00Z
            MMMM d, yyyy               | December 22, 2026               | 2026-12-22T00:00:00Z
            """)
    void readsDatesWithTheFormatOfTheSource(String dateFormat, String date, Instant expected) {
        String json = """
                {"data": {"items": [
                  {"headline": "Title", "links": {"web": "https://news.test/1"}, "date": "%s"}
                ]}}
                """.formatted(date);

        assertThat(parser.parse(json, TestSources.sourceWithDateFormat(dateFormat)).accepted())
                .extracting(Article::timestamp).containsExactly(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "1797926400, 2026-12-22T08:00:00Z",
            "1797926400123, 2026-12-22T08:00:00.123Z",
            "'\"1797926400\"', 2026-12-22T08:00:00Z"
    })
    void readsUnixDatesInSecondsOrMilliseconds(String date, Instant expected) {
        String json = """
                {"data": {"items": [
                  {"headline": "Title", "links": {"web": "https://news.test/1"}, "date": %s}
                ]}}
                """.formatted(date);

        assertThat(parser.parse(json, TestSources.sourceWithDateFormat("unix")).accepted())
                .extracting(Article::timestamp).containsExactly(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1797926400", "17979264001", "2026-12-22T08:00:00Z"})
    void rejectsNumbersThatAreNotUnixDates(String date) {
        String json = """
                {"data": {"items": [
                  {"headline": "Title", "links": {"web": "https://news.test/1"}, "date": "%s"}
                ]}}
                """.formatted(date);

        assertThat(parser.parse(json, TestSources.sourceWithDateFormat("unix")).rejected())
                .extracting(RejectedArticle::reason).containsExactly("invalid timestamp");
    }

    @Test
    void anEmptyItemDoesNotAffectTheOtherArticles() {
        String json = """
                {"data": {"items": [
                  null,
                  {"headline": "Valid", "links": {"web": "https://news.test/1"}, "date": "2026-12-22T08:00:00Z"}
                ]}}
                """;

        ParsedArticles articles = parser.parse(json, source);

        assertThat(articles.accepted()).extracting(Article::title).containsExactly("Valid");
        assertThat(articles.rejected()).hasSize(1);
    }

    @Test
    void failsWhenTheListOfArticlesIsNotFound() {
        assertThatThrownBy(() -> parser.parse("{\"data\": {\"items\": null}}", source))
                .hasMessageContaining("is not a list");

        assertThatThrownBy(() -> parser.parse("{\"status\": \"ok\"}", source)).isInstanceOf(RuntimeException.class);
    }
}
