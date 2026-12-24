package com.ragnews.ingestion.sentiment;

import static org.assertj.core.api.Assertions.assertThat;

import com.ragnews.common.NewsEmbedder;
import java.nio.file.Path;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Uses the real model and the examples of the project, with headlines that are not among them. */
class SentimentClassifierTest {

    private static final SentimentClassifier CLASSIFIER = new SentimentClassifier(
            new NewsEmbedder(), SentimentExamples.load(Path.of("../config/sentiment-examples.yaml")));

    @ParameterizedTest
    @CsvSource({
            "Retailer reports best quarter in its history, POSITIVE",
            "Doctors hail new drug that stops the disease, POSITIVE",
            "Ferry sinks leaving many passengers missing, NEGATIVE",
            "Factory closure leaves 400 workers without a job, NEGATIVE",
            "Senate committee to hold hearing on Thursday, NEUTRAL",
            "What time does the final start and where to watch it, NEUTRAL"
    })
    void distinguishesGoodBadAndNeutralNews(String title, Sentiment expected) {
        assertThat(CLASSIFIER.classify(title)).isEqualTo(expected);
    }
}
