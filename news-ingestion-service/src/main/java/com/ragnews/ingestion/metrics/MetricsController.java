package com.ragnews.ingestion.metrics;

import java.io.IOException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Gives the metrics to the dashboard, which is the page in resources/static. */
@RestController
class MetricsController {

    private final MetricsFile metricsFile;

    MetricsController(MetricsFile metricsFile) {
        this.metricsFile = metricsFile;
    }

    @GetMapping("/metrics")
    Metrics metrics() throws IOException {
        return metricsFile.current();
    }
}
