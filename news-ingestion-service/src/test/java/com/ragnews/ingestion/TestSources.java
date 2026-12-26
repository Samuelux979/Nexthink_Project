package com.ragnews.ingestion;

import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.config.ResponseMapping;
import java.net.URI;
import java.util.Map;

public final class TestSources {

    private TestSources() {
    }

    public static NewsSource source(String name, Map<String, String> headers, Map<String, String> params) {
        return source(name, headers, params, null);
    }

    public static NewsSource sourceWithDateFormat(String dateFormat) {
        return source("Example", Map.of(), Map.of(), dateFormat);
    }

    private static NewsSource source(
            String name, Map<String, String> headers, Map<String, String> params, String dateFormat) {
        return new NewsSource(
                name,
                URI.create("https://news.test/articles"),
                headers,
                params,
                "0 0 8 * * ?",
                "$.data.items",
                new ResponseMapping("$.headline", "$.body", "$.links.web", "$.date", dateFormat));
    }
}
