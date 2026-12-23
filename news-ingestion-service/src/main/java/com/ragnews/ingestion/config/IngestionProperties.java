package com.ragnews.ingestion.config;

import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ingestion")
public record IngestionProperties(
        Path sourcesFile,
        ZoneId timeZone,
        Duration requestTimeout,
        int maxAttempts,
        Duration retryDelay) {
}
