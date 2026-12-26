package com.ragnews.ingestion.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.UnaryOperator;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Reads sources.yaml. It is not bound with @ConfigurationProperties because Spring
 * drops characters such as "_" from map keys, which would break parameters like "api_key".
 */
public final class SourcesLoader {

    private SourcesLoader() {
    }

    public static List<NewsSource> load(Path file, UnaryOperator<String> placeholderResolver) {
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("Sources file not found: " + file.toAbsolutePath());
        }

        YAMLMapper mapper = YAMLMapper.builder()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();

        List<NewsSource> sources = mapper.readValue(file.toFile(), SourcesFile.class).sources();
        if (sources == null || sources.isEmpty()) {
            throw new IllegalStateException("No sources defined in " + file.toAbsolutePath());
        }

        long distinctNames = sources.stream().map(NewsSource::name).distinct().count();
        if (distinctNames < sources.size()) {
            throw new IllegalStateException("Source names must be unique in " + file.toAbsolutePath());
        }

        return sources.stream()
                .map(source -> source.resolve(placeholderResolver))
                .toList();
    }

    private record SourcesFile(List<NewsSource> sources) {
    }
}
