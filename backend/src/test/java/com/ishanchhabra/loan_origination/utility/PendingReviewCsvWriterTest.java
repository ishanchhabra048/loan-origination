package com.ishanchhabra.loan_origination.utility;

import com.ishanchhabra.loan_origination.model.PendingReview;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PendingReviewCsvWriterTest {

    @TempDir
    Path directory;

    @Test
    void writesUtf8EscapesTextProtectsAgainstFormulasAndReplacesSameDateFile() throws Exception {
        PendingReviewCsvWriter writer = new PendingReviewCsvWriter(directory.toString());
        LocalDate businessDate = LocalDate.of(2025, 12, 1);
        PendingReview review = new PendingReview(1, "=1+1", "परीक्षा, \"Name\"\nLine",
                new BigDecimal("100000.00"), businessDate.minusDays(3));

        writer.write(businessDate, List.of(review));

        Path csv = directory.resolve("pending_reviews_20251201.csv");
        String firstExport = Files.readString(csv, StandardCharsets.UTF_8);
        assertTrue(firstExport.contains("\"'=1+1\",\"परीक्षा, \"\"Name\"\"\nLine\",100000.00,2025-11-28,3,Yes"));

        writer.write(businessDate, List.of());
        assertEquals("ApplicationNumber,CustomerName,Amount,SubmissionDate,DaysWaiting,OverdueFlag\r\n",
                Files.readString(csv, StandardCharsets.UTF_8));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void failedRowWriteKeepsPreviousExportAndRemovesTemporaryFile() throws Exception {
        PendingReviewCsvWriter writer = new PendingReviewCsvWriter(directory.toString());
        LocalDate businessDate = LocalDate.of(2025, 12, 1);
        writer.write(businessDate, List.of());

        Path csv = directory.resolve("pending_reviews_20251201.csv");
        String previousExport = Files.readString(csv);
        PendingReview invalidReview = new PendingReview(1, "LOAN-1", "Customer",
                null, businessDate);

        assertThrows(NullPointerException.class, () -> writer.write(businessDate, List.of(invalidReview)));

        assertEquals(previousExport, Files.readString(csv));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
    }
}
