package com.ragnews.ingestion.parser;

import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.Option;
import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.config.ResponseMapping;
import com.ragnews.ingestion.model.Article;
import com.ragnews.ingestion.model.RejectedArticle;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Converts the JSON of any source into articles, following its responseMapping. */
@Component
public class ArticleParser {

    private static final Logger log = LoggerFactory.getLogger(ArticleParser.class);

    // A field that is missing in one article must not make the whole response fail
    private static final Configuration MISSING_FIELDS_AS_NULL =
            Configuration.defaultConfiguration().addOptions(Option.SUPPRESS_EXCEPTIONS);

    public ParsedArticles parse(String json, NewsSource source) {
        Object content = JsonPath.parse(json).read(source.itemsPath());
        if (!(content instanceof List<?> items)) {
            throw new IllegalStateException("itemsPath " + source.itemsPath() + " is not a list in the response");
        }
        log.debug("{}: {} articles found in the response", source.name(), items.size());

        List<Article> accepted = new ArrayList<>();
        List<RejectedArticle> rejected = new ArrayList<>();
        for (Object item : items) {
            readArticle(Objects.requireNonNullElse(item, Map.of()), source, accepted, rejected);
        }
        return new ParsedArticles(accepted, rejected);
    }

    private static void readArticle(
            Object item, NewsSource source, List<Article> accepted, List<RejectedArticle> rejected) {
        DocumentContext fields = JsonPath.using(MISSING_FIELDS_AS_NULL).parse(item);
        ResponseMapping mapping = source.responseMapping();

        String title = readText(fields, mapping.title());
        String content = readText(fields, mapping.content());
        String url = readText(fields, mapping.url());
        String dateText = readText(fields, mapping.timestamp());
        Instant timestamp = parseDate(dateText, mapping.dateFormatter());

        List<String> problems = findProblems(title, url, dateText, timestamp);
        if (problems.isEmpty()) {
            Article article = new Article(title, content, url, source.name(), timestamp);
            log.debug("{}: accepted {}", source.name(), article);
            accepted.add(article);
        } else {
            RejectedArticle article =
                    new RejectedArticle(title, url, source.name(), dateText, String.join(", ", problems));
            log.warn("{}: rejected {}", source.name(), article);
            rejected.add(article);
        }
    }

    private static List<String> findProblems(String title, String url, String dateText, Instant timestamp) {
        List<String> problems = new ArrayList<>();
        // Invisible characters or symbols alone cannot be classified or searched
        if (title.codePoints().noneMatch(Character::isLetterOrDigit)) {
            problems.add("missing title");
        }
        if (url.isEmpty()) {
            problems.add("missing url");
        }
        if (timestamp == null) {
            problems.add(dateText.isEmpty() ? "missing timestamp" : "invalid timestamp");
        }
        return problems;
    }

    private static String readText(DocumentContext fields, String path) {
        Object value = fields.read(path);
        return value == null ? "" : value.toString().strip().replaceAll("\\s+", " ");
    }

    private static Instant parseDate(String text, DateTimeFormatter formatter) {
        try {
            TemporalAccessor date = formatter.parseBest(text, Instant::from, LocalDate::from);
            return date instanceof LocalDate day
                    ? day.atStartOfDay(ZoneOffset.UTC).toInstant()
                    : Instant.from(date);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
