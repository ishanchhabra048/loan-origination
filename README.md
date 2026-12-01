# Newgen Mini Loan Origination System

Spring Boot and plain JDBC service for a MySQL loan database.

## Credit decisions and disbursement

| Starting status | Operation | Result |
| --- | --- | --- |
| `UNDER_REVIEW` | Approve an eligible loan | `APPROVED` |
| `UNDER_REVIEW` | Reject with a reason | `REJECTED` |
| `APPROVED` | Simulate disbursement of the full requested amount | `DISBURSED` |

Day 4 uses these transitions where assignment stage labels differ. Credit decisions do not change the amount or tenure. Rejection after approval is outside this workflow. Disbursement creates a database record and makes no payment transfer.

All routes below use the prefix `/api/loans/{id}`. Send JSON for POST requests. Reviewer and operator codes are supplied by the caller in this demo.

| Route | JSON body | Successful response |
| --- | --- | --- |
| `POST /approve` | `{"reviewerCode":"REV001","reason":"Credit review complete"}` | `200` with the approved application |
| `POST /reject` | `{"reviewerCode":"REV002","reason":"Insufficient supporting documents"}` | `200` with the rejected application |
| `GET /form` | None | `200` with a UTF-8 HTML attachment for a committed approval |
| `POST /disburse` | `{"userCode":"OPS001"}` | `200` with the persisted reference, amount, and disbursement details |
| `GET /disbursement` | None | `200` with the stored disbursement |
| `GET /history` | None | `200` with the chronological status history |

## Configuration and form storage

Set `DB_PASSWORD` before starting the app. The checked-in defaults use the local `loan_db` database and MySQL user `root`. Override `db.url` or `db.user` only if your setup differs. Day 4 uses the existing decision columns, disbursement constraints, and history table. An existing Day 3 database with migration 003 applied requires no Day 4 migration. The full schema script is for disposable or fresh databases because it drops existing tables.

Forms are saved under `var/loan-forms`. Keep the directory private to the application process and outside any public static file root. The default directory is ignored by Git. Form access in this milestone is controlled by persisted application state, with employee authentication outside the Day 4 scope.

Approval writes a new HTML file before committing the decision. A failure before the commit attempt rolls back the decision and removes the file if cleanup succeeds. A crash or an uncertain commit result can leave an orphan file. Downloads require a validated filename linked to a committed approval. If that file is missing, the endpoint returns `404`.

## Tests

Provide the same database configuration when running the Spring context test. Set `LOAN_TEST_DB_URL`, `LOAN_TEST_DB_USER`, and, if required, `LOAN_TEST_DB_PASSWORD` to run the integration tests on a dedicated MySQL database initialized with the application schema. The integration tests insert fictional records into the selected database. Run `.\mvnw.cmd test` on Windows.

## Overdue review utility

The utility checks all applications still in `UNDER_REVIEW`. It uses the configured business date, so a review pending for two calendar days is not overdue and a review pending for three days is. It never changes loan status. The database keeps one `REVIEW_OVERDUE` alert per application.

| Spring property | Default | Purpose |
| --- | --- | --- |
| `app.overdue-review.enabled` | `true` | Enables the daily scheduler. The manual endpoint remains available when disabled. |
| `app.overdue-review.time` | `09:00` | Daily run time in Asia/Kolkata, in 24-hour format. |
| `app.overdue-review.csv-directory` | `var/pending-reviews` | Private output directory. Keep it outside public static file roots. |

When the app is ready, the scheduler waits until the next configured time in Asia/Kolkata and then runs every 24 hours. The existing BusinessClock controls the business date used by the utility. It does not replay missed runs while the app was stopped. The automated Spring context test disables scheduling.

Send `POST /api/utilities/overdue-review/run` with no body to run it immediately. The response includes `result`, `applicationsProcessed`, `alertsCreated`, and the execution log details. `SUCCESS` and `PARTIAL` return HTTP 200. `FAILED` returns HTTP 500. Use `GET /api/utilities/overdue-review/alerts` and `GET /api/utilities/overdue-review/runs` to view stored records.

The UTF-8 export is named `pending_reviews_YYYYMMDD.csv`. Every pending review appears, including those with `OverdueFlag=No`. A successful export replaces that business date's previous file with a complete snapshot. When multiple instances share an output directory, the last completed export wins.

If processing fails before commit, the service attempts rollback, logs `FAILED` with zero committed counts, and leaves the CSV alone. If the commit outcome is unknown, it logs `PARTIAL` with the number of reviews checked and zero confirmed new alerts, and skips the export. A later run can safely retry because alerts have a unique key. If only CSV export fails, the log records `PARTIAL` and preserves the committed counts. A connection-close error after a confirmed commit is logged and the export still runs. Runs are logged on a separate connection. A database outage can prevent the log itself from being saved. The alerts and run logs are retained in MySQL.
