package com.ragnews.search;

import com.ragnews.common.NewsEmbedder;
import com.ragnews.common.OpenSearchClientFactory;
import java.net.URI;
import java.time.Duration;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class AppConfig {

    @Bean
    NewsEmbedder newsEmbedder() {
        return new NewsEmbedder();
    }

    @Bean
    OpenSearchClient openSearchClient(
            @Value("${opensearch.url}") URI url, @Value("${opensearch.timeout}") Duration timeout) {
        return OpenSearchClientFactory.create(url, timeout);
    }
}
