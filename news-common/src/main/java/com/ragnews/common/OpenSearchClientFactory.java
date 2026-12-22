package com.ragnews.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.net.URI;
import org.apache.hc.core5.http.HttpHost;
import org.opensearch.client.json.jackson.JacksonJsonpMapper;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.transport.httpclient5.ApacheHttpClient5TransportBuilder;

public final class OpenSearchClientFactory {

    private OpenSearchClientFactory() {
    }

    public static OpenSearchClient create(URI uri) {
        // The client still uses Jackson 2, so it needs its own mapper instead of Spring's Jackson 3 one
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        return new OpenSearchClient(ApacheHttpClient5TransportBuilder
                .builder(HttpHost.create(uri))
                .setMapper(new JacksonJsonpMapper(mapper))
                .build());
    }
}
