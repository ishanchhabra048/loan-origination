package com.ishanchhabra.loan_origination.utility;

import com.ishanchhabra.loan_origination.enums.LoanProduct;
import com.ishanchhabra.loan_origination.model.LoanApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class ApplicationFormGeneratorTest {

    @TempDir
    Path directory;

    @Test
    void formatsIndianCurrencyAndEscapesFormText() throws IOException {

        ApplicationFormGenerator generator = new ApplicationFormGenerator(directory);
        LoanApplication application = new LoanApplication();
        application.setApplicationId(42L);
        application.setApplicationNumber("LOAN-42");
        application.setCustomerId(123L);
        application.setBranchName("Central & <West>");
        application.setBranchCode("W<1>");
        application.setProduct(LoanProduct.EDUCATION);
        application.setRequestedAmount(new BigDecimal("1000000"));
        application.setTenureMonths(84);
        application.setMonthlyIncome(new BigDecimal("125000"));
        application.setExistingMonthlyObligations(new BigDecimal("5000"));
        application.setAnnualInterestRate(new BigDecimal("10"));
        application.setProposedEmi(new BigDecimal("16601.18"));
        application.setFoirPercentage(new BigDecimal("17.28"));
        application.setReviewerCode("R<1>");
        application.setDecisionReason("Verified <documents> & address");
        application.setDecidedAt(LocalDateTime.of(2026, 12, 1, 12, 30));

        application.setFormPath(generator.generate(application, "A & <B>"));
        String form = new String(generator.read(application), StandardCharsets.UTF_8);

        for (String expected : new String[] {
                "LOAN-42", "EDUCATION", "INR 10,00,000.00", "84 months", "INR 1,25,000.00",
                "INR 5,000.00", "10.00%", "INR 16,601.18", "17.28%", "01-12-2026 12:30:00",
                "A &amp; &lt;B&gt;", "R&lt;1&gt;", "APPROVED",
                "<dt>Customer ID</dt><dd>123</dd>", "Central &amp; &lt;West&gt;", "W&lt;1&gt;",
                "Verified &lt;documents&gt; &amp; address", "Loan Origination System",
                "Applicant Information", "Approved Loan Details", "Eligibility Assessment",
                "Credit Approval Information", "System-generated document", "@media print", "size: A4"
        }) {
            assertTrue(form.contains(expected), expected);
        }
        assertFalse(form.contains("<documents>"));
        assertFalse(form.contains("<West>"));
    }

    @Test
    void rejectsTraversalAnotherApplicationAndNoncanonicalUuids() throws IOException {

        ApplicationFormGenerator generator = new ApplicationFormGenerator(directory);
        LoanApplication application = new LoanApplication();
        application.setApplicationId(42L);
        application.setFormPath("../outside.html");
        assertThrows(IOException.class, () -> generator.read(application));

        application.setFormPath("loan-43-00000000-0000-0000-0000-000000000000.html");
        assertThrows(IOException.class, () -> generator.read(application));

        String shortUuidFilename = "loan-42-1-2-3-4-5.html";
        Path unrelatedFile = Files.writeString(directory.resolve(shortUuidFilename), "Keep this file");
        application.setFormPath(shortUuidFilename);
        assertThrows(IOException.class, () -> generator.read(application));
        assertThrows(IOException.class, () -> generator.delete(application));
        assertEquals("Keep this file", Files.readString(unrelatedFile));

        String uppercaseFilename = "loan-42-00000000-0000-0000-0000-00000000000A.html";
        Files.writeString(directory.resolve(uppercaseFilename), "Keep this file too");
        application.setFormPath(uppercaseFilename);
        assertThrows(IOException.class, () -> generator.read(application));
    }
}
