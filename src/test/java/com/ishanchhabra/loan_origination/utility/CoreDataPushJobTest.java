package com.ishanchhabra.loan_origination.utility;

import com.ishanchhabra.loan_origination.service.CoreDataPushService;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoreDataPushJobTest {

    @Test
    void continuesPollingAfterFailure() throws Exception {
        CoreDataPushService service = mock(CoreDataPushService.class);
        CountDownLatch retried = new CountDownLatch(1);
        doThrow(new SQLException("Injected poll failure"))
                .doAnswer(invocation -> {
                    retried.countDown();
                    return null;
                }).when(service).run();

        CoreDataPushJob job = new CoreDataPushJob(service, 1);
        try {
            job.start();
            assertTrue(retried.await(8, TimeUnit.SECONDS));
        } finally {
            job.stop();
        }
    }

    @Test
    void rejectsNonPositiveInterval() {
        CoreDataPushService service = mock(CoreDataPushService.class);
        assertThrows(IllegalArgumentException.class, () -> new CoreDataPushJob(service, 0));
    }
}
