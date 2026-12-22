package com.ragnews.ingestion;

import com.ragnews.common.NewsEmbedder;
import com.ragnews.common.OpenSearchClientFactory;
import java.net.URI;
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
    OpenSearchClient openSearchClient(@Value("${opensearch.url}") URI url) {
        return OpenSearchClientFactory.create(url);
    }
}
