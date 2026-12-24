package com.ragnews.common;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.opensearch.client.opensearch.OpenSearchClient;

class OpenSearchClientFactoryTest {

    @Test
    @Timeout(10)
    void doesNotWaitForeverWhenOpenSearchDoesNotAnswer() throws IOException {
        try (ServerSocket silentServer = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            URI url = URI.create("http://127.0.0.1:" + silentServer.getLocalPort());
            OpenSearchClient client = OpenSearchClientFactory.create(url, Duration.ofMillis(300));

            assertThatThrownBy(client::info).isInstanceOf(SocketTimeoutException.class);
        }
    }
}
