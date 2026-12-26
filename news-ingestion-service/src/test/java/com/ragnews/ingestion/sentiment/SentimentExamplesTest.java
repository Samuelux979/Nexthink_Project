package com.ragnews.ingestion.sentiment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SentimentExamplesTest {

    private static final String VALID = """
            positive: [Team wins, Sales grow, Patient cured]
            negative: [Team loses, Sales fall, Patient dies]
            neutral: [Team travels, Sales report published, Patient interviewed]
            """;

    @TempDir
    private Path directory;

    @Test
    void readsTheExamplesOfEachSentiment() throws IOException {
        assertThat(load(VALID).negative()).containsExactly("Team loses", "Sales fall", "Patient dies");
    }

    @Test
    void rejectsAnIncompleteFile() {
        assertThatThrownBy(() -> load(VALID.replace("neutral", "neutrall")))
                .as("misspelled sentiment")
                .hasMessageContaining("neutral");

        assertThatThrownBy(() -> load(VALID.replace(", Patient cured", "")))
                .as("too few examples")
                .hasMessageContaining("At least 3 positive examples");

        assertThatThrownBy(() -> load(VALID.replace("Sales fall", "''")))
                .as("empty example")
                .hasMessageContaining("negative examples");

        assertThatThrownBy(() -> SentimentExamples.load(directory.resolve("other.yaml")))
                .as("missing file")
                .hasMessageContaining("not found");
    }

    private SentimentExamples load(String yaml) throws IOException {
        return SentimentExamples.load(Files.writeString(directory.resolve("examples.yaml"), yaml));
    }
}
