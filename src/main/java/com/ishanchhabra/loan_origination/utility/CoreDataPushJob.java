package com.ishanchhabra.loan_origination.utility;

import com.ishanchhabra.loan_origination.service.CoreDataPushService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "app.core-data-push.enabled", havingValue = "true", matchIfMissing = true)
public class CoreDataPushJob {

    private static final Logger LOGGER = LoggerFactory.getLogger(CoreDataPushJob.class);

    private final CoreDataPushService service;
    private final long intervalSeconds;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();

    public CoreDataPushJob(CoreDataPushService service,
                           @Value("${app.core-data-push.interval-seconds:10}") long intervalSeconds) {
        if (intervalSeconds <= 0) {
            throw new IllegalArgumentException("Core data push interval must be greater than zero");
        }
        this.service = service;
        this.intervalSeconds = intervalSeconds;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        // Wait after each run finishes, so a slow poll never overlaps the next one.
        executor.scheduleWithFixedDelay(this::poll, 0, intervalSeconds, TimeUnit.SECONDS);
    }

    void poll() {
        try {
            service.run();
        } catch (SQLException | RuntimeException ex) {
            LOGGER.error("Core data push poll failed ({})", ex.getClass().getSimpleName());
        }
    }

    @PreDestroy
    public void stop() {
        executor.shutdownNow();
    }
}
