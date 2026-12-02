package com.ishanchhabra.loan_origination.utility;

import com.ishanchhabra.loan_origination.model.PendingReview;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class PendingReviewCsvWriter {

    private final Path directory;

    public PendingReviewCsvWriter(@Value("${app.overdue-review.csv-directory:var/pending-reviews}") String directory) {
        this.directory = Path.of(directory);
    }

    public void write(LocalDate businessDate, List<PendingReview> reviews) throws IOException {
        Files.createDirectories(directory);
        String date = businessDate.format(DateTimeFormatter.BASIC_ISO_DATE);
        Path destination = directory.resolve("pending_reviews_" + date + ".csv");
        Path temporaryFile = Files.createTempFile(directory, "pending_reviews_", ".tmp");

        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporaryFile, StandardCharsets.UTF_8)) {
                writer.write("ApplicationNumber,CustomerName,Amount,SubmissionDate,DaysWaiting,OverdueFlag\r\n");
                for (PendingReview review : reviews) {
                    String overdueFlag = "No";
                    if (review.isOverdueOn(businessDate)) {
                        overdueFlag = "Yes";
                    }

                    String applicationNumber = escapeCsvText(review.applicationNumber());
                    String customerName = escapeCsvText(review.customerName());
                    String amount = review.requestedAmount().toPlainString();
                    String submissionDate = review.submissionDate().toString();
                    String daysWaiting = Long.toString(review.daysWaitingOn(businessDate));
                    String row = String.join(",", applicationNumber, customerName, amount,
                            submissionDate, daysWaiting, overdueFlag);
                    writer.write(row + "\r\n");
                }
            }
            replaceCsv(temporaryFile, destination);
        } catch (IOException | RuntimeException ex) {
            try {
                Files.deleteIfExists(temporaryFile);
            } catch (IOException cleanupError) {
                ex.addSuppressed(cleanupError);
            }
            throw ex;
        }
    }

    private void replaceCsv(Path temporaryFile, Path destination) throws IOException {
        // Write the complete file before replacing any previous export for this date.
        try {
            Files.move(temporaryFile, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(temporaryFile, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private String escapeCsvText(String value) {
        String trimmed = value.stripLeading();
        boolean startsWithControlCharacter = value.startsWith("\t") || value.startsWith("\r") || value.startsWith("\n");
        boolean startsWithFormula = !trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0;
        // A leading apostrophe makes spreadsheet software treat the field as text.
        if (startsWithControlCharacter || startsWithFormula) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
