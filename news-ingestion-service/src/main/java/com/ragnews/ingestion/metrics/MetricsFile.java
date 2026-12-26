package com.ragnews.ingestion.metrics;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
public class MetricsFile {

    private static final Logger log = LoggerFactory.getLogger(MetricsFile.class);

    private final JsonMapper mapper = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build();
    private final Path file;
    private final List<IngestionRun> unsavedRuns = new ArrayList<>();

    public MetricsFile(@Value("${ingestion.metrics-file}") Path file) {
        this.file = file.toAbsolutePath();
    }

    /** Never throws: the metrics must not affect the ingestion. A run that cannot be saved is kept for later. */
    public synchronized void add(IngestionRun run) {
        unsavedRuns.add(run);
        try {
            write(read().with(unsavedRuns));
            unsavedRuns.clear();
        } catch (IOException e) {
            log.error("{}: the metrics could not be saved. They will be saved with the next run", run.source(), e);
        }
    }

    /** Includes the runs that could not be saved yet. */
    synchronized Metrics current() throws IOException {
        return read().with(unsavedRuns);
    }

    private Metrics read() throws IOException {
        if (!Files.exists(file)) {
            return Metrics.of(List.of());
        }

        byte[] json = Files.readAllBytes(file);
        try {
            return Metrics.of(mapper.readValue(json, Metrics.class).runs());
        } catch (JacksonException | NullPointerException e) {
            // NullPointerException: it is valid JSON, but without the runs
            Path damagedFile = file.resolveSibling(file.getFileName() + ".damaged-" + System.currentTimeMillis());
            Files.move(file, damagedFile);
            log.error("The metrics file was damaged. It is kept as {} and a new one is started", damagedFile);
            return Metrics.of(List.of());
        }
    }

    /** Writes another file first and then replaces the old one, so that it is never left half written. */
    private void write(Metrics metrics) throws IOException {
        Files.createDirectories(file.getParent());

        Path newFile = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(
                newFile,
                mapper.writeValueAsBytes(metrics),
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE,
                StandardOpenOption.SYNC);
        Files.move(newFile, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
