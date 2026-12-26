package com.ragnews.ingestion.fetcher;

import com.ragnews.ingestion.config.IngestionProperties;
import com.ragnews.ingestion.config.NewsSource;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriUtils;

/** Downloads the raw JSON of a source, retrying only the errors that may be temporary. */
@Component
public class NewsFetcher {

    private static final Logger log = LoggerFactory.getLogger(NewsFetcher.class);

    private final RestClient restClient;
    private final RetryTemplate retryTemplate;

    public NewsFetcher(RestClient restClient, IngestionProperties properties) {
        this.restClient = restClient;

        RetryPolicy retryPolicy = RetryPolicy.builder()
                .maxRetries(properties.maxAttempts() - 1)
                .delay(properties.retryDelay())
                .multiplier(2)
                .predicate(NewsFetcher::isTemporary)
                .build();
        this.retryTemplate = new RetryTemplate(retryPolicy);
    }

    public FetchedNews fetch(NewsSource source) {
        AtomicInteger failedRequests = new AtomicInteger();
        try {
            String json = retryTemplate.execute(() -> request(source, failedRequests));
            return new FetchedNews(json, failedRequests.get());
        } catch (RetryException e) {
            throw new FetchException(describe(e.getCause()), failedRequests.get());
        }
    }

    private String request(NewsSource source, AtomicInteger failedRequests) {
        log.debug("{}: sending request", source.name());

        try {
            String json = restClient.get()
                    .uri(buildUri(source))
                    .headers(headers -> source.headers().forEach(headers::set))
                    .retrieve()
                    .body(String.class);

            log.debug("{}: response received, {} characters", source.name(), json == null ? 0 : json.length());
            return json;
        } catch (RestClientException e) {
            failedRequests.incrementAndGet();
            log.warn("{}: request failed, {}", source.name(), describe(e));
            throw e;
        }
    }

    /** The url may already have encoded params of its own, so only the ones of "params" are encoded here. */
    private static URI buildUri(NewsSource source) {
        String url = source.url().toASCIIString();
        if (source.params().isEmpty()) {
            return URI.create(url);
        }

        String params = source.params().entrySet().stream()
                .map(param -> encode(param.getKey()) + "=" + encode(param.getValue()))
                .collect(Collectors.joining("&"));
        String separator = url.contains("?") ? "&" : "?";
        return URI.create(url + separator + params);
    }

    private static String encode(String text) {
        return UriUtils.encode(text, StandardCharsets.UTF_8);
    }

    private static boolean isTemporary(Throwable error) {
        if (error instanceof RestClientResponseException response) {
            return response.getStatusCode().is5xxServerError()
                    || response.getStatusCode().isSameCodeAs(HttpStatus.TOO_MANY_REQUESTS);
        }
        return error instanceof ResourceAccessException;
    }

    /** Leaves out the URL and the response body because they could contain the API key. */
    private static String describe(Throwable error) {
        if (error instanceof RestClientResponseException response) {
            return "HTTP " + response.getStatusCode().value();
        }

        Throwable cause = error.getCause() == null ? error : error.getCause();
        return cause.getClass().getSimpleName();
    }
}
