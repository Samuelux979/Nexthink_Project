package com.ragnews.ingestion;

import com.ragnews.common.NewsEmbedder;
import com.ragnews.common.OpenSearchClientFactory;
import com.ragnews.ingestion.config.IngestionProperties;
import com.ragnews.ingestion.config.NewsSource;
import com.ragnews.ingestion.config.SourcesLoader;
import com.ragnews.ingestion.sentiment.SentimentExamples;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(IngestionProperties.class)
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

    @Bean
    List<NewsSource> newsSources(IngestionProperties properties, Environment environment) {
        return SourcesLoader.load(properties.sourcesFile(), environment::resolvePlaceholders);
    }

    @Bean
    SentimentExamples sentimentExamples(IngestionProperties properties) {
        return SentimentExamples.load(properties.sentimentExamplesFile());
    }

    @Bean
    RestClient restClient(IngestionProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.requestTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.requestTimeout());

        return RestClient.builder()
                .requestFactory(requestFactory)
                // JSON is UTF-8, but Spring reads it as ISO-8859-1 if the API does not say that it is JSON
                .configureMessageConverters(converters ->
                        converters.withStringConverter(new StringHttpMessageConverter(StandardCharsets.UTF_8)))
                .build();
    }
}
