package com.ragnews.ingestion.sentiment;

import com.ragnews.common.NewsEmbedder;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Compares a title with example headlines and chooses the sentiment of the most similar ones. */
@Component
public class SentimentClassifier {

    private static final Logger log = LoggerFactory.getLogger(SentimentClassifier.class);

    private final NewsEmbedder newsEmbedder;
    private final Map<Sentiment, List<float[]>> exampleVectors = new EnumMap<>(Sentiment.class);

    public SentimentClassifier(NewsEmbedder newsEmbedder, SentimentExamples examples) {
        this.newsEmbedder = newsEmbedder;
        exampleVectors.put(Sentiment.POSITIVE, embedAll(examples.positive()));
        exampleVectors.put(Sentiment.NEGATIVE, embedAll(examples.negative()));
        exampleVectors.put(Sentiment.NEUTRAL, embedAll(examples.neutral()));
    }

    public Sentiment classify(String title) {
        float[] titleVector = newsEmbedder.embed(title);
        Map<Sentiment, Double> scores = new EnumMap<>(Sentiment.class);
        exampleVectors.forEach((sentiment, vectors) -> scores.put(sentiment, similarity(titleVector, vectors)));

        Sentiment sentiment = scores.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .orElseThrow()
                .getKey();
        log.debug("{}: \"{}\" {}", sentiment, title, scores);
        return sentiment;
    }

    private List<float[]> embedAll(List<String> examples) {
        return examples.stream().map(newsEmbedder::embed).toList();
    }

    /** Average of the closest examples, so that a single one does not decide and distant ones do not count. */
    private static double similarity(float[] vector, List<float[]> examples) {
        return examples.stream()
                .map(example -> dotProduct(vector, example))
                .sorted(Comparator.reverseOrder())
                .limit(SentimentExamples.MIN_EXAMPLES)
                .mapToDouble(Double::doubleValue)
                .average()
                .orElseThrow();
    }

    /** Equal to the cosine similarity, because the vectors of the model have length 1. */
    private static double dotProduct(float[] a, float[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }
}
