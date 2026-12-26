package com.ragnews.ingestion.config;

import com.jayway.jsonpath.JsonPath;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.Locale;
import java.util.Objects;

/** JSONPath of each field inside a single article. dateFormat is optional: without it, dates must be ISO-8601. */
public record ResponseMapping(String title, String content, String url, String timestamp, String dateFormat) {

    /** Seconds since 1970, which have 10 digits until the year 2286. With 3 digits more, they are milliseconds. */
    private static final DateTimeFormatter UNIX = new DateTimeFormatterBuilder()
            .appendValue(ChronoField.INSTANT_SECONDS, 10)
            .optionalStart()
            .appendValue(ChronoField.MILLI_OF_SECOND, 3)
            .toFormatter(Locale.ENGLISH)
            .withZone(ZoneOffset.UTC);

    public ResponseMapping {
        JsonPath.compile(Objects.requireNonNull(title, "responseMapping.title is required"));
        JsonPath.compile(Objects.requireNonNull(content, "responseMapping.content is required"));
        JsonPath.compile(Objects.requireNonNull(url, "responseMapping.url is required"));
        JsonPath.compile(Objects.requireNonNull(timestamp, "responseMapping.timestamp is required"));
        createFormatter(dateFormat);
    }

    public DateTimeFormatter dateFormatter() {
        return createFormatter(dateFormat);
    }

    /** UTC is only used when the date does not include its own time zone. */
    private static DateTimeFormatter createFormatter(String dateFormat) {
        return switch (dateFormat) {
            case null -> DateTimeFormatter.ISO_INSTANT;
            case "unix" -> UNIX;
            default -> DateTimeFormatter.ofPattern(dateFormat, Locale.ENGLISH).withZone(ZoneOffset.UTC);
        };
    }
}
