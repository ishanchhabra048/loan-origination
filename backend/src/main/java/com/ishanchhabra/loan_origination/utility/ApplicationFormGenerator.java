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
                <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>Loan application form</title>
                    <style>
                        * { box-sizing: border-box; }
                        body {
                            margin: 0; padding: 28px 16px; background: #edf0f4;
                            color: #172a40; font: 15px/1.45 Arial, sans-serif;
                        }
                        .document {
                            max-width: 210mm; margin: 0 auto; background: white;
                            border: 1px solid #ccd5df; overflow-wrap: anywhere;
                        }
                        header { background: #102b4e; color: white; padding: 24px 28px; }
                        .brand { margin: 0 0 5px; font-weight: bold; }
                        h1 { margin: 0; font-size: 28px; }
                        .reference { margin: 0 0 16px; font-size: 18px; }
                        .reference span { display: block; color: #43566a; font-size: 13px; }
                        .status {
                            display: inline-block; padding: 3px 9px; background: #f0f4fa;
                            color: #102b4e; border: 1px solid #b9c9dc; border-radius: 4px;
                            font-size: 13px; font-weight: bold;
                        }
                        main { padding: 22px 28px; }
                        section { margin-top: 18px; }
                        h2 {
                            margin: 0 0 8px; padding: 5px 0; border-bottom: 1px solid #ccd5df;
                            font-size: 16px; color: #102b4e;
                        }
                        dl { margin: 0; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px 20px; }
                        dt { color: #43566a; font-size: 13px; }
                        dd { margin: 1px 0 0; font-weight: bold; }
                        .highlights > div { padding: 8px 12px; background: #eef3f9; border: 1px solid #ccd5df; }
                        .highlights dd { font-size: 20px; color: #102b4e; }
                        .remarks { grid-column: 1 / -1; }
                        .remarks dd { white-space: pre-wrap; font-weight: normal; }
                        footer {
                            padding: 12px 28px; background: #f4f6f8;
                            border-top: 1px solid #ccd5df; color: #43566a; font-size: 12px;
                        }
                        @media screen and (max-width: 520px) {
                            header, main, footer { padding-left: 16px; padding-right: 16px; }
                            dl { grid-template-columns: minmax(0, 1fr); }
                        }
                        @page { size: A4; margin: 13mm; }
                        @media print {
                            body { background: white; padding: 0; font-size: 10pt; }
                            .document { max-width: none; border: 0; }
                            header, footer { padding: 9px 0; background: white; color: #102b4e; }
                            header { border-bottom: 2px solid #102b4e; }
                            main { padding: 9px 0; }
                            section { margin-top: 12px; }
                            h2 { break-after: avoid; }
                            dl > div, header, footer { break-inside: avoid; }
                            .status, .highlights > div { background: white; }
                        }
                    </style>
                </head>
                <body>
                <article class="document">
                    <header>
                        <p class="brand">Loan Origination System</p>
                        <h1>Loan application form</h1>
                        <span class="status" aria-label="Status at decision: APPROVED">APPROVED</span>
                    </header>
                    <main>
                        <p class="reference"><span>Application number</span><strong>%s</strong></p>
                        <dl class="highlights">
                            <div><dt>Approved amount</dt><dd>%s</dd></div>
                            <div><dt>Proposed EMI</dt><dd>%s</dd></div>
                        </dl>
                        <section>
                            <h2>Applicant Information</h2>
                            <dl>
                                <div><dt>Customer name</dt><dd>%s</dd></div>
                                <div><dt>Customer ID</dt><dd>%s</dd></div>
                                <div><dt>Monthly income</dt><dd>%s</dd></div>
                                <div><dt>Existing monthly obligations</dt><dd>%s</dd></div>
                            </dl>
                        </section>
                        <section>
                            <h2>Approved Loan Details</h2>
                            <dl>
                                <div><dt>Product</dt><dd>%s</dd></div>
                                <div><dt>Tenure</dt><dd>%d months</dd></div>
                                <div><dt>Annual interest rate</dt><dd>%s%%</dd></div>
                                <div><dt>Branch name</dt><dd>%s</dd></div>
                                <div><dt>Branch code</dt><dd>%s</dd></div>
                            </dl>
                        </section>
                        <section>
                            <h2>Eligibility Assessment</h2>
                            <dl><div><dt>FOIR</dt><dd>%s%%</dd></div></dl>
                        </section>
                        <section>
                            <h2>Credit Approval Information</h2>
                            <dl>
                                <div><dt>Reviewer</dt><dd>%s</dd></div>
                                <div><dt>Decision date and time</dt><dd>%s</dd></div>
                                <div class="remarks"><dt>Decision remarks</dt><dd>%s</dd></div>
                            </dl>
                        </section>
                    </main>
                    <footer>System-generated document from the Loan Origination System.</footer>
                </article>
                </body>
                </html>
                """.formatted(
                HtmlUtils.htmlEscape(loan.getApplicationNumber()),
                formatInr(loan.getRequestedAmount()),
                formatInr(loan.getProposedEmi()),
                HtmlUtils.htmlEscape(customerName),
                loan.getCustomerId() == null ? "—" : loan.getCustomerId(),
                formatInr(loan.getMonthlyIncome()),
                formatInr(loan.getExistingMonthlyObligations()),
                loan.getProduct().name(),
                loan.getTenureMonths(),
                twoDecimals(loan.getAnnualInterestRate()),
                optionalText(loan.getBranchName()),
                optionalText(loan.getBranchCode()),
                twoDecimals(loan.getFoirPercentage()),
                HtmlUtils.htmlEscape(loan.getReviewerCode()),
                loan.getDecidedAt().format(DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm:ss")),
                optionalText(loan.getDecisionReason()));
    }

    private String optionalText(String value) {
        return value == null || value.isBlank() ? "—" : HtmlUtils.htmlEscape(value);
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
