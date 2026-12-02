package com.ishanchhabra.loan_origination.utility;

import com.ishanchhabra.loan_origination.model.LoanApplication;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.BufferedWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Component
public class ApplicationFormGenerator {

    private final Path directory;

    public ApplicationFormGenerator() {
        this(Path.of("var", "loan-forms"));
    }

    public ApplicationFormGenerator(Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
    }

    public String generate(LoanApplication application, String customerName) throws IOException {

        String filename = "loan-" + application.getApplicationId() + "-" + UUID.randomUUID() + ".html";
        Path form = directory.resolve(filename);
        String html = render(application, customerName);

        Files.createDirectories(directory);
        // CREATE_NEW fails if the filename already exists. Open before the cleanup block
        // so a failed open cannot cause us to delete someone else's form.
        BufferedWriter writer = Files.newBufferedWriter(form, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        try (writer) {
            writer.write(html);
        } catch (IOException ex) {
            try {
                Files.deleteIfExists(form);
            } catch (IOException cleanupError) {
                ex.addSuppressed(cleanupError);
            }
            throw ex;
        }
        return filename;
    }

    public byte[] read(LoanApplication application) throws IOException {

        Path form = resolve(application.getApplicationId(), application.getFormPath());
        // NOFOLLOW_LINKS refuses to open a symbolic link in place of the form.
        try (InputStream input = Files.newInputStream(form, LinkOption.NOFOLLOW_LINKS)) {
            return input.readAllBytes();
        }
    }

    public void delete(LoanApplication application) throws IOException {

        Files.deleteIfExists(resolve(application.getApplicationId(), application.getFormPath()));
    }

    private Path resolve(long applicationId, String filename) throws IOException {

        String prefix = "loan-" + applicationId + "-";
        String extension = ".html";
        if (filename == null || !filename.startsWith(prefix) || !filename.endsWith(extension)) {
            throw new IOException("Invalid stored application form filename");
        }

        String uuidText = filename.substring(prefix.length(), filename.length() - extension.length());
        UUID uuid;
        try {
            uuid = UUID.fromString(uuidText);
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid stored application form filename", ex);
        }

        // UUID.fromString also accepts short groups. Require the original, lowercase UUID spelling.
        if (!uuid.toString().equals(uuidText)) {
            throw new IOException("Invalid stored application form filename");
        }
        return directory.resolve(filename);
    }

    private String render(LoanApplication loan, String customerName) {

        return """
                <!doctype html>
                <html lang="en">
                <head><meta charset="utf-8"><title>Loan application form</title></head>
                <body>
                <h1>Loan application form</h1>
                <dl>
                <dt>Application number</dt><dd>%s</dd>
                <dt>Customer name</dt><dd>%s</dd>
                <dt>Product</dt><dd>%s</dd>
                <dt>Approved amount</dt><dd>%s</dd>
                <dt>Tenure</dt><dd>%d months</dd>
                <dt>Monthly income</dt><dd>%s</dd>
                <dt>Existing monthly obligations</dt><dd>%s</dd>
                <dt>Annual interest rate</dt><dd>%s%%</dd>
                <dt>Proposed EMI</dt><dd>%s</dd>
                <dt>FOIR</dt><dd>%s%%</dd>
                <dt>Reviewer</dt><dd>%s</dd>
                <dt>Decision date and time</dt><dd>%s</dd>
                <dt>Status at decision</dt><dd>APPROVED</dd>
                </dl>
                </body>
                </html>
                """.formatted(
                HtmlUtils.htmlEscape(loan.getApplicationNumber()),
                HtmlUtils.htmlEscape(customerName),
                loan.getProduct().name(),
                formatInr(loan.getRequestedAmount()),
                loan.getTenureMonths(),
                formatInr(loan.getMonthlyIncome()),
                formatInr(loan.getExistingMonthlyObligations()),
                twoDecimals(loan.getAnnualInterestRate()),
                formatInr(loan.getProposedEmi()),
                twoDecimals(loan.getFoirPercentage()),
                HtmlUtils.htmlEscape(loan.getReviewerCode()),
                loan.getDecidedAt().format(DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm:ss")));
    }

    private String formatInr(BigDecimal amount) {

        String roundedAmount = twoDecimals(amount);
        int decimalPoint = roundedAmount.indexOf('.');
        String rupees = roundedAmount.substring(0, decimalPoint);
        String decimalPart = roundedAmount.substring(decimalPoint);

        // Group the last three digits first, then group the remaining digits in pairs.
        int lastGroupStart = Math.max(0, rupees.length() - 3);
        StringBuilder groupedRupees = new StringBuilder(rupees.substring(lastGroupStart));
        int groupEnd = lastGroupStart;
        while (groupEnd > 0) {
            int groupStart = Math.max(0, groupEnd - 2);
            String group = rupees.substring(groupStart, groupEnd);
            groupedRupees.insert(0, group + ",");
            groupEnd = groupStart;
        }
        return "INR " + groupedRupees + decimalPart;
    }

    private String twoDecimals(BigDecimal amount) {

        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
