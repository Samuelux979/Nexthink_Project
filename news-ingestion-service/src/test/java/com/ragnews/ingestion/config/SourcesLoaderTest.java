package com.ragnews.ingestion.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SourcesLoaderTest {

    private static final String VALID = """
            sources:
              - name: Example
                url: https://news.test/articles
                params: { api_key: "${KEY}", limit: 10 }
                schedule: "0 0 8 * * ?"
                itemsPath: $.items
                responseMapping: { title: $.title, content: $.text, url: $.url, timestamp: $.date }
            """;

    @TempDir
    private Path directory;

    @Test
    void loadsTheSourcesOfTheProject() {
        List<NewsSource> sources = SourcesLoader.load(Path.of("../config/sources.yaml"), value -> value);

        assertThat(sources).extracting(NewsSource::name).containsExactly("NewsAPI", "SpaceflightNews");
    }

    @Test
    void replacesVariablesAndKeepsParameterNames() throws IOException {
        NewsSource source = load(VALID, "secret");

        assertThat(source.params()).containsEntry("api_key", "secret").containsEntry("limit", "10");
        assertThat(source.missingValues()).isEmpty();
        assertThat(source.toString()).doesNotContain("secret");
    }

    @Test
    void detectsMissingKeys() throws IOException {
        assertThat(load(VALID, "").missingValues()).containsExactly("api_key");
        assertThat(load(VALID.replace("\"${KEY}\"", ""), "").missingValues()).containsExactly("api_key");
        assertThat(load(VALID, "${KEY}").missingValues()).containsExactly("api_key");
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThatThrownBy(() -> load(VALID.replace("0 0 8", "0 0 99"), "secret"))
                .as("invalid cron")
                .hasMessageContaining("99");

        assertThatThrownBy(() -> load(VALID.replace("itemsPath", "itemPath"), "secret"))
                .as("misspelled property")
                .hasMessageContaining("itemsPath is required");

        assertThatThrownBy(() -> load(VALID.replace("url: $.url, ", ""), "secret"))
                .as("missing mapping")
                .hasMessageContaining("responseMapping.url is required");

        assertThatThrownBy(() -> load(VALID.replace("$.date }", "$.date, dateFormat: invalid }"), "secret"))
                .as("invalid date format")
                .hasMessageContaining("pattern letter");

        assertThatThrownBy(() -> load(VALID.replace("https://", ""), "secret"))
                .as("url without scheme")
                .hasMessageContaining("url must start with");

        assertThatThrownBy(() -> load(VALID + VALID.replace("sources:\n", ""), "secret"))
                .as("repeated name")
                .hasMessageContaining("must be unique");
    }

    private NewsSource load(String yaml, String key) throws IOException {
        Path file = Files.writeString(directory.resolve("sources.yaml"), yaml);
        return SourcesLoader.load(file, value -> value.replace("${KEY}", key)).getFirst();
    }
}
