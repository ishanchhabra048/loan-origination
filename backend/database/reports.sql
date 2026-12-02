-- Newgen LOS | Day 6A read-only report queries
-- Question marks are JDBC bind parameters. Workbench instructions are at the end.

-- 1. Application register
-- Bind product twice, then status twice. Use SQL NULL for each omitted filter.
SELECT a.application_number, c.name AS customer_name, a.product,
       a.requested_amount, a.proposed_emi, a.status, DATE(a.submitted_at) AS submission_date
FROM loan_application a
JOIN customer c ON c.customer_id = a.customer_id
WHERE (? IS NULL OR a.product = ?)
  AND (? IS NULL OR a.status = ?)
ORDER BY a.application_id DESC;

-- 2A. Pipeline by product and status (no parameters)
SELECT product, status, COUNT(*) AS application_count,
       SUM(requested_amount) AS total_requested_amount
FROM loan_application
GROUP BY product, status
ORDER BY product, status;

-- 2B. Pipeline by branch and product (no parameters)
-- Group by branch code. MIN keeps one display name if old rows use different spellings.
SELECT branch_code, MIN(branch_name) AS branch_name, product,
       COUNT(*) AS application_count, SUM(requested_amount) AS total_requested_amount
FROM loan_application
GROUP BY branch_code, product
ORDER BY branch_code, product;

-- 3A. Daily disbursements
-- Bind 1: start date at 00:00:00. Bind 2: end date at 23:59:59 (inclusive).
SELECT DATE(d.disbursed_at) AS report_period, NULL AS branch_code, NULL AS branch_name,
       COUNT(*) AS disbursement_count, SUM(d.amount) AS total_disbursed_amount
FROM disbursement d
JOIN loan_application a ON a.application_id = d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at <= ?
GROUP BY report_period
ORDER BY report_period;

-- 3B. Daily disbursements by branch
-- Bind 1: start date at 00:00:00. Bind 2: end date at 23:59:59 (inclusive).
SELECT DATE(d.disbursed_at) AS report_period, a.branch_code, MIN(a.branch_name) AS branch_name,
       COUNT(*) AS disbursement_count, SUM(d.amount) AS total_disbursed_amount
FROM disbursement d
JOIN loan_application a ON a.application_id = d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at <= ?
GROUP BY report_period, a.branch_code
ORDER BY report_period, a.branch_code;

-- 3C. Monthly disbursements
-- Bind 1: start date at 00:00:00. Bind 2: end date at 23:59:59 (inclusive).
SELECT DATE_FORMAT(d.disbursed_at, '%Y-%m') AS report_period, NULL AS branch_code, NULL AS branch_name,
       COUNT(*) AS disbursement_count, SUM(d.amount) AS total_disbursed_amount
FROM disbursement d
JOIN loan_application a ON a.application_id = d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at <= ?
GROUP BY report_period
ORDER BY report_period;

-- 3D. Monthly disbursements by branch
-- Bind 1: start date at 00:00:00. Bind 2: end date at 23:59:59 (inclusive).
SELECT DATE_FORMAT(d.disbursed_at, '%Y-%m') AS report_period, a.branch_code, MIN(a.branch_name) AS branch_name,
       COUNT(*) AS disbursement_count, SUM(d.amount) AS total_disbursed_amount
FROM disbursement d
JOIN loan_application a ON a.application_id = d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at <= ?
GROUP BY report_period, a.branch_code
ORDER BY report_period, a.branch_code;

-- 3E. Quarterly disbursements
-- Bind 1: start date at 00:00:00. Bind 2: end date at 23:59:59 (inclusive).
SELECT CONCAT(YEAR(d.disbursed_at), '-Q', QUARTER(d.disbursed_at)) AS report_period, NULL AS branch_code, NULL AS branch_name,
       COUNT(*) AS disbursement_count, SUM(d.amount) AS total_disbursed_amount
FROM disbursement d
JOIN loan_application a ON a.application_id = d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at <= ?
GROUP BY report_period
ORDER BY report_period;

-- 3F. Quarterly disbursements by branch
-- Bind 1: start date at 00:00:00. Bind 2: end date at 23:59:59 (inclusive).
SELECT CONCAT(YEAR(d.disbursed_at), '-Q', QUARTER(d.disbursed_at)) AS report_period, a.branch_code, MIN(a.branch_name) AS branch_name,
       COUNT(*) AS disbursement_count, SUM(d.amount) AS total_disbursed_amount
FROM disbursement d
JOIN loan_application a ON a.application_id = d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at <= ?
GROUP BY report_period, a.branch_code
ORDER BY report_period, a.branch_code;

-- 4. Overdue reviews
-- Bind the same business date twice. Calculations use calendar days.
SELECT a.application_number, c.name AS customer_name, a.requested_amount,
       DATE(a.submitted_at) AS submission_date,
       DATEDIFF(?, a.submitted_at) AS days_waiting
FROM loan_application a
JOIN customer c ON c.customer_id = a.customer_id
WHERE a.status = 'UNDER_REVIEW' AND DATEDIFF(?, a.submitted_at) > 2
ORDER BY days_waiting DESC, a.application_id;

-- 5. Customers with applications and no disbursement (no parameters)
SELECT c.customer_id, c.name AS customer_name
FROM customer c
WHERE EXISTS (SELECT 1 FROM loan_application a WHERE a.customer_id = c.customer_id)
  AND NOT EXISTS (
      SELECT 1
      FROM loan_application a
      JOIN disbursement d ON d.application_id = a.application_id
      WHERE a.customer_id = c.customer_id
  )
ORDER BY c.customer_id;

-- 6. Repeat applicants (no parameters)
SELECT c.customer_id, c.name AS customer_name, COUNT(*) AS application_count,
       SUM(a.requested_amount) AS total_requested_amount
FROM customer c
JOIN loan_application a ON a.customer_id = c.customer_id
GROUP BY c.customer_id, c.name
HAVING COUNT(*) > 1
ORDER BY application_count DESC, c.customer_id;

-- MySQL Workbench examples. Copy the desired SELECT separately.
-- Substitute its question marks with these session variables in binding order:
-- 1. SET @product = 'PERSONAL', @status = NULL;
--    Replace ? in order with @product, @product, @status, @status.
-- 3. SET @start_at = '2026-12-01 00:00:00', @end_at = '2026-12-31 23:59:59';
--    Replace ? in order with @start_at, @end_at.
-- 4. SET @business_date = '2026-12-31';
--    Replace both ? with @business_date.
