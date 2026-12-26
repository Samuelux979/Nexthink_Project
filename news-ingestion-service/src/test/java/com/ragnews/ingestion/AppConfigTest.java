package com.ragnews.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ragnews.ingestion.config.IngestionProperties;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AppConfigTest {

    @Test
    void readsAccentsEvenIfTheApiDoesNotSayThatItIsJson() {
        IngestionProperties properties = new IngestionProperties(null, null, null, Duration.ofSeconds(1), 1, null);
        RestClient.Builder builder = new AppConfig().restClient(properties).mutate();
        MockRestServiceServer.bindTo(builder).build().expect(anything())
                .andRespond(withSuccess("Café".getBytes(StandardCharsets.UTF_8), MediaType.TEXT_PLAIN));

        assertThat(builder.build().get().uri("https://news.test").retrieve().body(String.class)).isEqualTo("Café");
    }
}
