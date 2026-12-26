package com.ragnews.ingestion.config;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.scheduling.support.CronExpression;

/** One entry of sources.yaml. Invalid values are rejected here so that the service does not start with them. */
public record NewsSource(
        String name,
        URI url,
        Map<String, String> headers,
        Map<String, String> params,
        String schedule,
        String itemsPath,
        ResponseMapping responseMapping) {

    public NewsSource {
        Objects.requireNonNull(name, "source name is required");
        Objects.requireNonNull(url, "url is required");
        if (!"http".equals(url.getScheme()) && !"https".equals(url.getScheme())) {
            throw new IllegalArgumentException("url must start with http:// or https://");
        }

        Objects.requireNonNull(responseMapping, "responseMapping is required");
        CronExpression.parse(Objects.requireNonNull(schedule, "schedule is required"));
        JsonPath.compile(Objects.requireNonNull(itemsPath, "itemsPath is required"));

        headers = headers == null ? Map.of() : headers;
        params = params == null ? Map.of() : params;
    }

    NewsSource resolve(UnaryOperator<String> resolver) {
        return new NewsSource(
                name,
                url,
                resolveValues(headers, resolver),
                resolveValues(params, resolver),
                schedule,
                itemsPath,
                responseMapping);
    }

    /** Names of the headers and params that are empty or still contain an unresolved ${VARIABLE}. */
    public List<String> missingValues() {
        return Stream.concat(headers.entrySet().stream(), params.entrySet().stream())
                .filter(entry -> entry.getValue().isBlank() || entry.getValue().contains("${"))
                .map(Map.Entry::getKey)
                .toList();
    }

    /** Headers and params may contain API keys, so they must not reach the logs. */
    @Override
    public String toString() {
        return "NewsSource[" + name + "]";
    }

    private static Map<String, String> resolveValues(Map<String, String> values, UnaryOperator<String> resolver) {
        return values.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        entry -> entry.getValue() == null ? "" : resolver.apply(entry.getValue())));
    }
}
