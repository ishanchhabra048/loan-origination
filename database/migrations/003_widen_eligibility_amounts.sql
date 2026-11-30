-- Apply to an existing loan database before deploying Day 3.
-- Draft amounts and obligations can yield assessments wider than the original columns.
ALTER TABLE loan_application
    MODIFY COLUMN proposed_emi DECIMAL(16,2) NULL,
    MODIFY COLUMN foir_percentage DECIMAL(20,2) NULL;
