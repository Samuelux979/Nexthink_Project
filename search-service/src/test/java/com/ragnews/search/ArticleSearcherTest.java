package com.ragnews.search;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ArticleSearcherTest {

    @ParameterizedTest
    @ValueSource(doubles = {-0.1, 81, Double.NaN})
    void doesNotStartWithAnImpossibleMinimumScore(double minScore) {
        assertThatThrownBy(() -> new ArticleSearcher(null, "news", minScore))
                .hasMessageContaining("between 0 and 1");
    }
}
