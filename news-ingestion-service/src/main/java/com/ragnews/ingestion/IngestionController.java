package com.ragnews.ingestion;

import com.ragnews.ingestion.metrics.IngestionRun;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Runs the ingestion on demand, without waiting for the schedule. */
@RestController
class IngestionController {

    private static final Logger log = LoggerFactory.getLogger(IngestionController.class);

    private final IngestionService ingestionService;

    IngestionController(IngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping("/ingestions")
    List<IngestionRun> ingest() {
        log.info("Ingestion requested manually");
        return ingestionService.ingestAll();
    }
}
