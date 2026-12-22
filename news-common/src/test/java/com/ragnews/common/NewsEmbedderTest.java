package com.ragnews.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NewsEmbedderTest {

    private final NewsEmbedder embedder = new NewsEmbedder();

    @Test
    void returnsVectorsWithTheExpectedDimension() {
        assertThat(embedder.embed("Oil prices rise")).hasSize(NewsEmbedder.DIMENSION);
    }

    @Test
    void placesRelatedTextsCloserThanUnrelatedOnes() {
        float[] query = embedder.embed("stock market crash");
        float[] related = embedder.embed("Wall Street tumbles as investors dump tech shares");
        float[] unrelated = embedder.embed("Museum returns looted bronzes to Nigeria");

        assertThat(cosine(query, related)).isGreaterThan(cosine(query, unrelated));
    }

    private static double cosine(float[] a, float[] b) {
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        return dot / Math.sqrt(normA * normB);
    }
}
