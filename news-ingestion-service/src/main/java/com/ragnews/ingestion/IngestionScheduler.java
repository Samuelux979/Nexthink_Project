package com.ragnews.ingestion;

import com.ragnews.ingestion.config.IngestionProperties;
import com.ragnews.ingestion.config.NewsSource;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.CronTrigger;

/** Registers one cron task per source. @Scheduled cannot be used because the schedules come from sources.yaml. */
@Configuration
@EnableScheduling
class IngestionScheduler implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(IngestionScheduler.class);

    private final List<NewsSource> sources;
    private final IngestionService ingestionService;
    private final IngestionProperties properties;

    IngestionScheduler(
            List<NewsSource> sources,
            IngestionService ingestionService,
            IngestionProperties properties) {
        this.sources = sources;
        this.ingestionService = ingestionService;
        this.properties = properties;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        for (NewsSource source : sources) {
            registrar.addTriggerTask(
                    () -> ingestionService.ingest(source),
                    new CronTrigger(source.schedule(), properties.timeZone()));
            log.info("{}: scheduled with cron '{}' ({})", source.name(), source.schedule(), properties.timeZone());
        }
    }
}
