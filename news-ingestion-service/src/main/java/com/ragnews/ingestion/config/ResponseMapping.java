package com.ragnews.ingestion.config;

import com.jayway.jsonpath.JsonPath;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

/** JSONPath of each field inside a single article. dateFormat is optional: without it, dates must be ISO-8601. */
public record ResponseMapping(String title, String content, String url, String timestamp, String dateFormat) {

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
        return dateFormat == null
                ? DateTimeFormatter.ISO_INSTANT
                : DateTimeFormatter.ofPattern(dateFormat, Locale.ENGLISH).withZone(ZoneOffset.UTC);
    }
}
