package com.ishanchhabra.loan_origination.utility;

import com.ishanchhabra.loan_origination.controller.UtilityController;
import com.ishanchhabra.loan_origination.model.UtilityRun;
import com.ishanchhabra.loan_origination.service.OverdueReviewService;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class OverdueReviewJobTest {

    @Test
    void findsNextConfiguredRunInKolkata() {
        LocalTime runTime = LocalTime.of(9, 15);
        ZonedDateTime beforeRun = ZonedDateTime.parse("2026-12-01T03:00Z");
        assertEquals(ZonedDateTime.parse("2026-12-01T09:15+05:30[Asia/Kolkata]"),
                OverdueReviewJob.nextRunAfter(beforeRun, runTime));

        ZonedDateTime atRunTime = ZonedDateTime.parse("2026-12-01T03:45Z");
        assertEquals(ZonedDateTime.parse("2026-12-02T09:15+05:30[Asia/Kolkata]"),
                OverdueReviewJob.nextRunAfter(atRunTime, runTime));
    }

    @Test
    void manualAndScheduledExecutionCallTheSameServiceAndJobHandlesFailure() throws SQLException {
        OverdueReviewService service = mock(OverdueReviewService.class);
        UtilityRun run = new UtilityRun(1L, "OVERDUE_REVIEW", null, null, "SUCCESS", 3, 1, null);
        when(service.run()).thenThrow(new SQLException("Test failure")).thenReturn(run);
        OverdueReviewJob job = new OverdueReviewJob(service, "09:00");

        try {
            job.runOnce();
            job.runOnce();
            assertEquals(run, new UtilityController(service).runOverdueReview().getBody());
            verify(service, times(3)).run();
        } finally {
            job.stop();
        }
    }
}
