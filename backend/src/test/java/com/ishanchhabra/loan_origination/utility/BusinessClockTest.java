
package com.ishanchhabra.loan_origination.utility;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BusinessClockTest {

    @Test
    void shouldReturnCurrentDate() {

        BusinessClock clock = new BusinessClock("");

        assertEquals(LocalDate.now(), clock.today());
    }

    @Test
    void shouldReturnConfiguredDate() {

        BusinessClock clock = new BusinessClock("2026-12-05");

        assertEquals(
                LocalDate.of(2026, 12, 5),
                clock.today()
        );
    }

    @Test
    void shouldUseBusinessDateInTimestamp() {

        BusinessClock clock = new BusinessClock("2026-12-05");

        assertEquals(
                LocalDate.of(2026, 12, 5),
                clock.now().toLocalDate()
        );
    }
}
