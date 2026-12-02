# Newgen Mini Loan Origination System

Spring Boot and plain JDBC service for a MySQL loan database, with a React employee portal.

## Repository layout

```text
backend/       Spring Boot and Maven Wrapper (.mvn/, src/, pom.xml, mvnw, mvnw.cmd)
  database/    Schema, migrations, and report queries
  var/         Private generated forms and review CSVs (ignored by Git)
frontend/      React and Vite application
docs/          Project documentation and local private plans
```

## Credit decisions and disbursement

| Starting status | Operation | Result |
| --- | --- | --- |
| `UNDER_REVIEW` | Approve an eligible loan | `APPROVED` |
| `UNDER_REVIEW` | Reject with a reason | `REJECTED` |
| `APPROVED` | Simulate disbursement of the full requested amount | `DISBURSED` |

Day 4 uses these transitions where assignment stage labels differ. Credit decisions do not change the amount or tenure. Rejection after approval is outside this workflow. Disbursement creates a database record and makes no payment transfer.

All routes below use the prefix `/api/loans/{id}`. Send a Bearer token for every loan request. The server records the authenticated employee ID for submissions, credit decisions, and disbursements.

| Route | JSON body | Successful response |
| --- | --- | --- |
| `POST /approve` | `{"reason":"Credit review complete"}` | `200` with the approved application |
| `POST /reject` | `{"reason":"Insufficient supporting documents"}` | `200` with the rejected application |
| `GET /form` | None | `200` with a UTF-8 HTML attachment for a committed approval |
| `POST /disburse` | None | `200` with the persisted reference, amount, and disbursement details |
| `GET /disbursement` | None | `200` with the stored disbursement |
| `GET /history` | None | `200` with the chronological status history |

## Configuration and form storage

Set `DB_PASSWORD` before starting the app. The checked-in defaults use the local `loan_db` database and MySQL user `root`. Override `db.url` or `db.user` only if your setup differs. Day 4 uses the existing decision columns, disbursement constraints, and history table. An existing Day 3 database with migration 003 applied requires no Day 4 migration. The full schema script is for disposable or fresh databases because it drops existing tables.

Forms are saved under `backend/var/loan-forms` when the backend runs from `backend/`. The database stores only the filename, so existing forms moved there keep their references. Keep the directory private to the application process and outside any public static file root. The default directory is ignored by Git. Form access requires an authenticated employee and a persisted approval.

Approval writes a new HTML file before committing the decision. A failure before the commit attempt rolls back the decision and removes the file if cleanup succeeds. A crash or an uncertain commit result can leave an orphan file. Downloads require a validated filename linked to a committed approval. If that file is missing, the endpoint returns `404`.

## Tests

Set `DB_PASSWORD` for the Spring context test. Set `LOAN_TEST_DB_URL`, `LOAN_TEST_DB_USER`, and, if required, `LOAN_TEST_DB_PASSWORD` to run the integration tests on a dedicated MySQL database initialized with `backend/database/schema.sql`. The integration tests insert fictional records into the selected database. From the repository root, run `cd backend` and then `.\mvnw.cmd test` on Windows.

## Overdue review utility

The utility checks all applications still in `UNDER_REVIEW`. It uses the configured business date, so a review pending for two calendar days is not overdue and a review pending for three days is. It never changes loan status. The database keeps one `REVIEW_OVERDUE` alert per application.

| Spring property | Default | Purpose |
| --- | --- | --- |
| `app.overdue-review.enabled` | `true` | Enables the daily scheduler. The manual endpoint remains available when disabled. |
| `app.overdue-review.time` | `09:00` | Daily run time in Asia/Kolkata, in 24-hour format. |
| `app.overdue-review.csv-directory` | `var/pending-reviews` | Resolves to `backend/var/pending-reviews` when the backend runs from `backend/`. Keep it outside public static file roots. |

When the app is ready, the scheduler waits until the next configured time in Asia/Kolkata and then runs every 24 hours. The existing BusinessClock controls the business date used by the utility. It does not replay missed runs while the app was stopped. The automated Spring context test disables scheduling.

Send `POST /api/utilities/overdue-review/run` with an ADMIN token and no body to run it immediately. The response includes `result`, `applicationsProcessed`, `alertsCreated`, and the execution log details. `SUCCESS` and `PARTIAL` return HTTP 200. `FAILED` returns HTTP 500. Use `GET /api/utilities/overdue-review/alerts` and `GET /api/utilities/overdue-review/runs` to view stored records.

The UTF-8 export is named `pending_reviews_YYYYMMDD.csv`. Every pending review appears, including those with `OverdueFlag=No`. A successful export replaces that business date's previous file with a complete snapshot. When multiple instances share an output directory, the last completed export wins.

If processing fails before commit, the service attempts rollback, logs `FAILED` with zero committed counts, and leaves the CSV alone. If the commit outcome is unknown, it logs `PARTIAL` with the number of reviews checked and zero confirmed new alerts, and skips the export. A later run can safely retry because alerts have a unique key. If only CSV export fails, the log records `PARTIAL` and preserves the committed counts. A connection-close error after a confirmed commit is logged and the export still runs. Runs are logged on a separate connection. A database outage can prevent the log itself from being saved. The alerts and run logs are retained in MySQL.

## Core data push utility

Day 5B polls MySQL for `DISBURSED` applications. The job locks and rechecks each loan, copies its customer, approved amount, and disbursement data into `ng_core_banking`, then records the direct `DISBURSED` to `EXIT` transition with an application history entry by `SYSTEM`. The database writes for each loan share one transaction. The original disbursement remains available through its existing endpoint.

| Spring property | Default | Purpose |
| --- | --- | --- |
| `app.core-data-push.enabled` | `true` | Enables polling when the application starts. Automated tests disable it. |
| `app.core-data-push.interval-seconds` | `10` | Positive delay in seconds after a poll finishes. The first poll starts when the app is ready. |

Every poll checks the current status in MySQL. A failed loan can retry on the next poll or after a restart, and it does not stop the other loans. A matching existing core row is retained and the loan can move to `EXIT`. A conflicting row is reported and left intact. If commit cannot be confirmed, the next poll checks the persisted status and unique application key before acting.

For a manual demonstration, start the app with polling enabled and use an existing `DISBURSED` application ID. Verify `EXIT` via `GET /api/loans/{id}`, the `CORE_DATA_PUSH` action via `GET /api/loans/{id}/history`, and one row in `ng_core_banking` for that ID. No extra REST endpoint is needed.

Nonempty polls and input query failures are logged to `utility_run` under `CORE_DATA_PUSH`. The processed count records confirmed completions. Empty polls produce no log rows. If the database is unavailable, the job can still log the failure to the application log. Review or archive older utility logs operationally, since recurring failures can keep adding rows.

## Employee authentication

If migration 004 has not already been applied to your existing database, select the correct database in the MySQL client and run it once.

```sql
USE loan_db;
SOURCE C:/projects/loan-origination/backend/database/migrations/004_create_users.sql
```

For a fresh setup the full schema already creates `users`. The full schema drops existing tables.

### Create employees manually

Run these PowerShell commands from the repository root with a JDK installed. They use the backend's existing Spring Security dependency and print a BCrypt hash for each password. Use distinct passwords of at least 12 characters and no more than 72 UTF-8 bytes.

```powershell
cd backend
.\mvnw.cmd -q dependency:build-classpath '-Dmdep.outputFile=target/bcrypt-classpath.txt'
$classpath = (Get-Content target/bcrypt-classpath.txt -Raw).Trim()
$hashScript = @'
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
String password = System.getenv("LOCAL_BCRYPT_PASSWORD");
if (password.isBlank() || password.length() < 12 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) { System.err.println("Use at least 12 characters and at most 72 UTF-8 bytes"); } else { System.out.println(new BCryptPasswordEncoder().encode(password)); }
/exit
'@

foreach ($role in @('ADMIN', 'USER')) {
    $env:LOCAL_BCRYPT_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host "$role password" -AsSecureString)).Password
    try {
        Write-Host "$role BCrypt hash"
        $hashScript | jshell --class-path $classpath --feedback silent
    } finally {
        Remove-Item Env:LOCAL_BCRYPT_PASSWORD
    }
}
```

In MySQL, replace the email placeholders with distinct lowercase addresses and the hash placeholders with the hashes you generated. Paste only hashes into SQL.

```sql
INSERT INTO users (name, email, password_hash, role)
VALUES ('Initial Admin', '<admin-email>', '<admin-bcrypt-hash>', 'ADMIN');

INSERT INTO users (name, email, password_hash, role)
VALUES ('Initial User', '<user-email>', '<user-bcrypt-hash>', 'USER');
```

### Start the backend

The backend listens on port 8080. From the repository root, enter `backend/` so forms and CSVs resolve to the right location. If `DB_PASSWORD` and `JWT_SECRET` are already set in this terminal, run only the directory and Maven commands. The other commands are for first-time setup.

```powershell
cd backend
$jwtBytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($jwtBytes)
$rng.Dispose()
$env:JWT_SECRET = [Convert]::ToBase64String($jwtBytes)
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'MySQL password' -AsSecureString)).Password

.\mvnw.cmd spring-boot:run
```

Changing the signing key invalidates previously issued tokens. The token lifetime defaults to 3,600 seconds through `app.auth.token-ttl-seconds`. Browser requests are allowed from `http://localhost:5173` for the local React frontend.

In IntelliJ, keep the repository root open. In the Maven tool window, detach the old root POM if it is still listed, link `backend/pom.xml`, and reload Maven projects. Edit the existing Spring Boot run configuration in place. Select the imported backend module, keep the same main class, and set **Working directory** to `$PROJECT_DIR$/backend`. Leave its environment variables as they are and keep the configuration local. If you previously set an absolute CSV output override, check that it points to the intended directory.

In Postman, send `POST /api/auth/login` with JSON containing your employee email and password. Copy `accessToken` from the response and select **Bearer Token** in the Authorization tab for protected requests. `GET /api/auth/me` returns the current employee ID, name, email, and role. Missing, invalid, expired, or inactive-account tokens return `401`. A valid token with insufficient permission returns `403`.

| Operation | ADMIN | USER |
| --- | --- | --- |
| Customer and product APIs | Yes | Yes |
| Draft creation and editing, submission, loan details, history, forms and disbursement details | Yes | Yes |
| Approval, rejection, disbursement and overdue utility APIs | Yes | No |
| Reporting routes | Yes | No |

Submit and disburse take no request body. Approve accepts an optional JSON reason. Reject requires a JSON reason. Old `userCode` and `reviewerCode` values do not affect audit history. Employee actions use `EMP-<id>` and internal jobs continue under their existing system identity.

Employees are loaded from MySQL on every authenticated request so role changes and deactivation apply to existing tokens. For a local demo, keep account provisioning on the trusted machine and send tokens only over loopback or HTTPS.

## SQL reports

In Postman, log in at `POST /api/auth/login` with an ADMIN account. Use the returned `accessToken` under **Authorization → Bearer Token**. All report requests use GET with an empty body. Expect `401` without a valid token and `403` with a USER token.

All paths below start with `/api/reports`.

| Path | Parameters | What it returns |
| --- | --- | --- |
| `/application-register` | Optional `product` and `status`, such as `PERSONAL` and `DRAFT` | One row per matching application. Drafts can have a null EMI and submission date. |
| `/pipeline` | `groupBy=product-status` (default) or `groupBy=branch-product` | Application counts and requested totals by the selected grouping. |
| `/disbursements` | Required `startDate` and `endDate` in `YYYY-MM-DD`. Optional `groupBy=daily\|monthly\|quarterly` and `branchWise=true`. Defaults are daily and overall. | Counts and actual disbursed amounts for the inclusive range. Periods are calendar dates, months, or quarters. Completed `EXIT` loans are included. |
| `/overdue-reviews` | None | Currently under review for more than two calendar days as of the business date. |
| `/customers-without-disbursement` | None | Customer ID and name for applicants who have never received a disbursement. |
| `/repeat-applicants` | None | Customer ID, name, application count, and total requested amount across all statuses. |

Invalid filter values, reversed date ranges, and unsupported groups return `400`. An empty result is `[]`. Overall disbursement rows have null branch fields. Branch reports group by branch code and choose the minimum recorded branch name within each group as the display label. Months and quarters show totals within the requested range, so the first and last periods can be partial.

`backend/database/reports.sql` contains the twelve parameterized SELECT statements and MySQL Workbench substitution instructions. The integration tests run those statements against the same data used by the APIs and compare the rows. Run the report integration tests against a fresh isolated schema for repeatable fixture totals.

## Employee frontend

Start the Spring Boot backend on port 8080 with its existing database and JWT
environment settings. Use existing employee accounts. From the repository root:

```powershell
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. The backend allows this exact browser origin.
The API defaults to http://localhost:8080. For a different local backend, copy
`.env.example` to `.env.local`, adjust `VITE_API_BASE_URL`, and restart Vite.
Vite environment variables are visible in the browser. Keep credentials and
signing secrets in the backend environment.

Run `npm run build` to create `dist/`. Stop the dev server before running
`npm run preview`, since both use port 5173.

Sign in as an ADMIN or USER. Both roles can open Dashboard, Customers, and Loan
Applications. ADMIN also sees Credit Review, Disbursements, Reports, and
Utilities.
Refresh a selected route to confirm the session and route are restored.
As a USER, open `/reports` directly to verify that access is denied while the
session stays active. Log out and revisit `/dashboard` to confirm the redirect.

The dashboard uses `GET /api/loans` for current status counts and the five newest
applications. The Approved card counts applications currently in APPROVED.
The ADMIN dashboard also uses `GET /api/reports/disbursements` for the total of
recorded payouts, including EXIT loans. USER sessions skip that report request.

On **Customers**, search by ID, a partial name, or a 10-digit mobile number.
Use **New Customer** to register an employee-managed customer record. The
confirmation shows the assigned ID and links to the details page. The details
page shows the customer record and associated loan applications in read-only
form. Search results keep address and KYC details off the table.

On **Loan Applications**, filter by product or status, or open a loan to view
its details and history. Create a draft from this list or from a customer
record. Both employee roles can edit and submit drafts. The backend returns the
stored EMI, FOIR, eligibility result, and any reasons after submission.

ADMIN employees can open **Credit Review** to approve eligible applications
or reject with a reason. Open **Disbursements** to confirm a simulated payout
for the full approved amount. Both roles can open loan details to view a
recorded payout and download the backend-generated HTML form. Use **Refresh
application** to see a later EXIT transition and its SYSTEM history entry.

On **Reports**, choose a report, set its filters if needed, and select
**Generate Report**. Reports show the search results and aggregates returned
by the backend. The Overdue Reviews report is read-only.

On **Utilities**, select **Run Utility Now** to run overdue review and refresh
the historical alerts and execution log. Select **Download CSV** to save the
existing export for the current business date. The download does not run the
utility. The default server directory is `backend/var/pending-reviews/`.
CoreDataPush execution logs are unavailable through the API.

The app stores the JWT in sessionStorage, typically scoped to the browser tab.
It survives a refresh and is available to scripts on the same origin, so an XSS
vulnerability could expose it. There is no refresh token. The backend checks
permissions on requests regardless of what the frontend displays.
