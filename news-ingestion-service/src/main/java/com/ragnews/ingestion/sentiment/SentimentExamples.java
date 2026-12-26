package com.ragnews.ingestion.sentiment;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** Headlines of each sentiment, read from sentiment-examples.yaml. */
public record SentimentExamples(List<String> positive, List<String> negative, List<String> neutral) {

    static final int MIN_EXAMPLES = 3;

    public SentimentExamples {
        requireExamples("positive", positive);
        requireExamples("negative", negative);
        requireExamples("neutral", neutral);
    }

    public static SentimentExamples load(Path file) {
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("Sentiment examples file not found: " + file.toAbsolutePath());
        }

        YAMLMapper mapper = YAMLMapper.builder()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
        return mapper.readValue(file.toFile(), SentimentExamples.class);
    }

    private static void requireExamples(String sentiment, List<String> examples) {
        if (examples == null
                || examples.size() < MIN_EXAMPLES
                || examples.stream().anyMatch(example -> example == null || example.isBlank())) {
            throw new IllegalArgumentException(
                    "At least " + MIN_EXAMPLES + " " + sentiment + " examples are required, and none can be empty");
        }
    }
}
