package com.ishanchhabra.loan_origination.utility;

import com.ishanchhabra.loan_origination.service.OverdueReviewService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "app.overdue-review.enabled", havingValue = "true", matchIfMissing = true)
public class OverdueReviewJob {

    private static final Logger LOGGER = LoggerFactory.getLogger(OverdueReviewJob.class);
    private static final ZoneId SCHEDULE_ZONE = ZoneId.of("Asia/Kolkata");

    private final OverdueReviewService overdueReviewService;
    private final LocalTime runTime;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
    private boolean started;

    public OverdueReviewJob(OverdueReviewService overdueReviewService,
                            @Value("${app.overdue-review.time:09:00}") String runTime) {
        this.overdueReviewService = overdueReviewService;
        this.runTime = LocalTime.parse(runTime);
    }

    @EventListener(ApplicationReadyEvent.class)
    public synchronized void start() {
        if (started || executor.isShutdown()) {
            return;
        }

        ZonedDateTime now = ZonedDateTime.now(SCHEDULE_ZONE);
        ZonedDateTime firstRun = nextRunAfter(now, runTime);

        // Wait until the next configured local time, then run every 24 hours.
        long initialDelay = Duration.between(now, firstRun).toMillis();
        long dailyPeriod = TimeUnit.DAYS.toMillis(1);
        executor.scheduleAtFixedRate(this::runOnce, initialDelay, dailyPeriod, TimeUnit.MILLISECONDS);
        started = true;
    }

    static ZonedDateTime nextRunAfter(ZonedDateTime now, LocalTime runTime) {
        ZonedDateTime localNow = now.withZoneSameInstant(SCHEDULE_ZONE);
        LocalDate today = localNow.toLocalDate();
        ZonedDateTime scheduledToday = ZonedDateTime.of(today, runTime, SCHEDULE_ZONE);
        if (scheduledToday.isAfter(localNow)) {
            return scheduledToday;
        }

        LocalDate tomorrow = today.plusDays(1);
        return ZonedDateTime.of(tomorrow, runTime, SCHEDULE_ZONE);
    }

    void runOnce() {
        try {
            overdueReviewService.run();
        } catch (SQLException | RuntimeException ex) {
            // An exception escaping a fixed-rate task would cancel future runs.
            LOGGER.error("Scheduled overdue review could not complete ({})", ex.getClass().getSimpleName());
        }
    }

    @PreDestroy
    public synchronized void stop() {
        executor.shutdownNow();
    }
}
