# Mini Loan Origination Application

A Newgen campus assignment by **Ishan Chhabra**. This employee-facing application takes a PERSONAL or EDUCATION loan from customer registration through eligibility, credit review, simulated disbursement, and automatic core banking exit. It keeps the decision, payout reference, and application history available for review.

## What the application does

- Registers customers, searches by ID, name or mobile, and prevents duplicate mobile numbers.
- Creates and edits drafts, enforces one active application per customer and product, and calculates EMI and FOIR using configurable lending rules.
- Supports credit decisions, downloadable A4-ready HTML approval forms, and a single full-amount simulated payout.
- Runs scheduled overdue reviews, exports a downloadable CSV, and pushes disbursed cases into a simulated core banking table.
- Provides a role-aware React dashboard, six reports, and an audit history for each loan.

## Architecture and repository

```text
React employee portal → Spring Boot REST API → MySQL
                         Controllers → services → JDBC DAOs
                         Background jobs → private HTML and CSV files
```

| Location | Contents |
| --- | --- |
| [backend/](backend/) | Maven wrapper, Spring Boot source and tests |
| [backend/database/](backend/database/) | SQL schema, migrations and reports |
| [frontend/](frontend/) | React application, CSS and npm lockfile |
| [docs/](docs/) | Three submission PDFs |
| `backend/var/` | Private runtime output, created as needed and ignored by Git |

| Technology | Project configuration |
| --- | --- |
| Java and build | Java 17 compilation target, Spring Boot 4.2.0, Maven 3.10.1 via the wrapper |
| Data | Plain JDBC, MySQL Connector/J 26.10.0, MySQL InnoDB |
| Web | React 19.3.1, React Router 7.18.7, Vite 7.3.8, Axios 1.21.1, plain CSS |
| Security | Spring Security 7.2.0, BCrypt passwords, HS256 JWT bearer tokens |

Frontend versions are resolved in [package-lock.json](frontend/package-lock.json). See [pom.xml](backend/pom.xml) for the backend build.

## Local setup

### 1. Install prerequisites

Use a JDK 17 or newer with `java` and `jshell` on PATH, Node.js `^20.19.0 || >=22.12.0` with npm, and MySQL with its CLI or Workbench. The schema requires MySQL 8.0.16 or newer. MySQL 8.4 is recommended for reproducing the isolated test setup below. The Maven wrapper downloads Maven and dependencies when needed.

The PowerShell examples use `mysql` on PATH. If Windows cannot find it, add the MySQL installation's `bin` directory to PATH or invoke `mysql.exe` by its full path.

### 2. Initialize a fresh database

> **Warning:** [schema.sql](backend/database/schema.sql) selects `loan_db` and contains `DROP TABLE` statements. Run it only on a new or deliberately disposable local MySQL instance. If a `loan_db` database already exists with records you need, stop here and use the migration instructions.

From the repository root, open the MySQL client with `mysql -u root -p`, then run:

```sql
SHOW DATABASES LIKE 'loan_db';
```

Only if the result is empty, load the fresh schema from the same client.

```sql
SOURCE backend/database/schema.sql;
```

The schema creates nine tables and seeds PERSONAL and EDUCATION in `product_config`. Product amount limits, tenure limits, minimum income, annual rate and co-borrower rules come from that table.

**Existing database.** Inspect the installed schema and apply only missing migrations to the intended database, in numeric order. [Migration 003](backend/database/migrations/003_widen_eligibility_amounts.sql) widens the nullable EMI and FOIR columns. [Migration 004](backend/database/migrations/004_create_users.sql) creates `users`. Back up existing data before applying a migration. Fresh installs already include both changes.

### 3. Configure the backend

In a PowerShell terminal at the repository root, run the following. Generate a new signing key for first-time setup. Reuse the same securely stored key across restarts if existing tokens should remain valid.

```powershell
Set-Location backend
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'MySQL password' -AsSecureString)).Password
$jwtBytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($jwtBytes) } finally { $rng.Dispose() }
$env:JWT_SECRET = [Convert]::ToBase64String($jwtBytes)
```

| Setting | Default or purpose |
| --- | --- |
| `DB_PASSWORD` | Required database password. Enter it in the terminal or private IDE settings. |
| `JWT_SECRET` | Required Base64 signing key containing at least 32 random bytes. |
| `db.url` and `db.user` | `jdbc:mysql://localhost:3306/loan_db` and `root`. Use `DB_URL` and `DB_USER` environment overrides when your setup differs. |
| `app.business-date` | Blank uses the backend's local date. Set `YYYY-MM-DD` for a controlled demonstration. |
| `app.auth.token-ttl-seconds` | `3600` seconds. |
| `app.overdue-review.enabled` | `true`. Controls scheduled runs. Manual runs remain available. |
| `app.overdue-review.time` | `09:00`, using the job's fixed Asia/Kolkata zone. |
| `app.core-data-push.enabled` | `true`. Enables background polling. |
| `app.core-data-push.interval-seconds` | `10` seconds between completed polls. |
| `app.overdue-review.csv-directory` | `var/pending-reviews`, relative to the backend working directory by default. |
| Approval form output | `var/loan-forms` relative to the working directory, set by `ApplicationFormGenerator`. |

For a business-date or schedule override, set the corresponding property locally in the Spring run configuration. The checked-in [application.properties](backend/src/main/resources/application.properties) contains safe defaults. Keep credentials in environment variables or local IDE settings. If you keep a local credential file, store it under the ignored `.secrets/` directory. Keep JWTs and customer records out of Git.

### 4. Create employee accounts

Accounts are provisioned manually. Use distinct passwords of at least 12 characters and no more than 72 UTF-8 bytes. From `backend/`, generate two BCrypt hashes with the existing Spring Security dependency.

```powershell
.\mvnw.cmd -q dependency:build-classpath '-Dmdep.outputFile=target/bcrypt-classpath.txt'
$bcryptClasspath = (Get-Content target/bcrypt-classpath.txt -Raw).Trim()
$bcryptScript = @'
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
String password = System.getenv("LOCAL_BCRYPT_PASSWORD");
if (password.isBlank() || password.length() < 12 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) { System.err.println("Use at least 12 characters and at most 72 UTF-8 bytes"); } else { System.out.println(new BCryptPasswordEncoder().encode(password)); }
/exit
'@

foreach ($employeeRole in @('ADMIN', 'USER')) {
    $env:LOCAL_BCRYPT_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host "$employeeRole password" -AsSecureString)).Password
    try {
        $bcryptScript | jshell --class-path $bcryptClasspath --feedback silent
    } finally {
        Remove-Item Env:LOCAL_BCRYPT_PASSWORD
    }
}
```

In the MySQL client, select your fresh application database. Replace each hash placeholder locally with its generated BCrypt hash. The email addresses are fictional.

```sql
USE loan_db;
INSERT INTO users (name, email, password_hash, role)
VALUES ('Demo Admin', 'admin@example.test', '<admin-bcrypt-hash>', 'ADMIN'),
       ('Demo User', 'user@example.test', '<user-bcrypt-hash>', 'USER');
```

### 5. Start the backend and frontend

Use the same configured terminal from `backend/`.

```powershell
.\mvnw.cmd spring-boot:run
```

The default backend is [http://localhost:8080](http://localhost:8080). In IntelliJ, load `backend/pom.xml` as the Maven project and set the run configuration's working directory to `$PROJECT_DIR$/backend`. Starting from this directory places relative form and CSV output under `backend/var/`.

In a second terminal at the repository root:

```powershell
Set-Location frontend
npm ci
npm run dev
```

Open [http://localhost:5173](http://localhost:5173). The API base defaults to `http://localhost:8080`. To override it, copy [`.env.example`](frontend/.env.example) to `.env.local`, set `VITE_API_BASE_URL`, and restart Vite. The backend allows the exact browser origin `http://localhost:5173`. Vite variables are visible in the browser, so keep them free of secrets.

To generate the production bundle from `frontend/`:

```powershell
npm run build
```

## Roles and loan lifecycle

| Operation | USER | ADMIN |
| --- | --- | --- |
| Register and search customers, view product rules | Yes | Yes |
| Create, edit and submit drafts, view loan history and approved forms | Yes | Yes |
| View recorded disbursements | Yes | Yes |
| Approve, reject and disburse | No | Yes |
| Reports, overdue runs, alerts, execution history and CSV download | No | Yes |

- `DRAFT → UNDER_REVIEW` when eligibility passes, or `DRAFT → REJECTED` with all failed rules.
- `UNDER_REVIEW → APPROVED` generates the HTML form. A reviewer can instead move the loan to `REJECTED` with a reason.
- `APPROVED → DISBURSED → EXIT` records the full payout, then pushes the core record and logs a `CORE_DATA_PUSH` action by `SYSTEM` in the same transaction as the move to EXIT.

The dashboard status counts show each application's current state. When a loan moves from `DISBURSED` to `EXIT`, it leaves the Disbursed count. Its recorded payout still contributes to the ADMIN dashboard's total disbursed amount.

## Reports and utilities

The six ADMIN reports are available in the React portal and under `/api/reports`. [reports.sql](backend/database/reports.sql) contains twelve query variants across six report families. Eight use bind parameters and four require no input.

| GET path | Filters and output |
| --- | --- |
| `/api/reports/application-register` | Optional `product` and `status`. Includes application, customer, amount, EMI and submission date. |
| `/api/reports/pipeline` | `groupBy=product-status` or `branch-product`. Counts and sums requested amounts. |
| `/api/reports/disbursements` | Required inclusive `startDate` and `endDate` in ISO format, optional `groupBy` of daily, monthly or quarterly, and `branchWise`. Totals actual payouts including EXIT cases. |
| `/api/reports/overdue-reviews` | Current under-review cases waiting more than two calendar days. |
| `/api/reports/customers-without-disbursement` | Customers with an application and no payout. |
| `/api/reports/repeat-applicants` | Repeat customers, application count and total requested amount. |

**Overdue review.** The job checks pending reviews daily. ADMIN can also select **Run Utility Now**. It creates at most one persistent alert per overdue loan and exports all pending reviews with `OverdueFlag`. **Download CSV** serves the existing `pending_reviews_YYYYMMDD.csv` for the business date. A header-only CSV is valid when there are no pending reviews.

**CoreDataPush.** `DISBURSED → CoreDataPush processing → EXIT`. The utility automatically transfers customer and loan details into `NG_CORE_BANKING`, records `CORE_DATA_PUSH` as `SYSTEM` in application history and moves the loan to `EXIT` in one transaction. A unique application key prevents duplicate records. If the transaction rolls back, the loan remains `DISBURSED` for a later retry, including after restart.

## REST API overview

Use `POST /api/auth/login` with email and password to obtain a token. Send it as `Authorization: Bearer <accessToken>` for protected requests. The frontend attaches it using Axios.

| Area | Endpoints |
| --- | --- |
| Identity | `POST /api/auth/login`, `GET /api/auth/me` |
| Customers and products | `POST /api/customers`, `GET /api/customers/{id}`, `GET /api/customers/search?name=...` or `?mobile=...`, `GET /api/products`, `GET /api/products/{product}` |
| Loan drafts and history | `GET` and `POST /api/loans`, `GET` and `PUT /api/loans/{id}`, `GET /api/loans/customer/{customerId}`, `POST /api/loans/{id}/submit`, `GET /api/loans/{id}/history` |
| Credit and payout | `POST /api/loans/{id}/approve`, `/reject`, `/disburse`. `GET /api/loans/{id}/form` and `/disbursement` read stored results. |
| Overdue utility | Under `/api/utilities/overdue-review`, use `POST /run` or `GET /alerts`, `/runs`, `/download`. |

Customer registration allows up to 100 characters for the name and 255 each for the address and KYC details. The server sets the creation timestamp using the configured business date and current time.

Loan creation and draft edits require positive whole months. Amount, income and obligations must fit `DECIMAL(15,2)` exactly. Extra trailing zeros are accepted. Omitting obligations defaults them to zero. Invalid precision or size returns HTTP 400 before a write. Product limits apply on submission, so a PERSONAL draft for INR 49,999.99 can be saved but fails eligibility.

Submit and disburse require no body. Approval accepts an optional JSON `reason`. Rejection requires it. The backend supplies the audit identity.

## Automated tests

Use a **fresh isolated schema and dedicated account for each full integration run**. The application schema starts with reset statements, so the procedure below extracts only its table definitions and seed data. The test account receives permissions on its test schema only. If possible, use a separate local MySQL instance. The example uses MySQL 8.4 on port 3306 and works with a separate schema on that server.

From the repository root in a **separate PowerShell terminal**, create a unique test schema and account. MySQL prints a generated test password. Keep it local and use it only when prompted below.

```powershell
$testTag = [Guid]::NewGuid().ToString('N').Substring(0, 12)
$testSchema = "loan_test_$testTag"
$testUser = "loan_test_$testTag"
$testPort = 3306

$schemaText = Get-Content backend/database/schema.sql -Raw
$ddlStart = $schemaText.IndexOf('CREATE TABLE customer')
if ($ddlStart -lt 0) { throw 'Could not locate the table definitions' }
$testDdl = $schemaText.Substring($ddlStart)
if ($testDdl -match '(?im)^\s*(DROP|TRUNCATE|DELETE|USE|CREATE\s+DATABASE)\b') {
    throw 'Unexpected reset or database-selection statement'
}

mysql --protocol=TCP -h localhost -P $testPort -u root -p -e "CREATE DATABASE $testSchema CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; CREATE USER '$testUser'@'localhost' IDENTIFIED BY RANDOM PASSWORD; GRANT SELECT, INSERT, UPDATE, DELETE ON $testSchema.* TO '$testUser'@'localhost';"
if ($LASTEXITCODE -ne 0) { throw 'Test database setup failed' }

$testDdl | mysql --protocol=TCP -h localhost -P $testPort -u root -p --database=$testSchema
if ($LASTEXITCODE -ne 0) { throw 'Test schema import failed' }

$env:LOAN_TEST_DB_URL = "jdbc:mysql://localhost:${testPort}/$testSchema"
$env:LOAN_TEST_DB_USER = $testUser
$env:LOAN_TEST_DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Generated test-account password' -AsSecureString)).Password
$env:DB_URL = $env:LOAN_TEST_DB_URL
$env:DB_USER = $env:LOAN_TEST_DB_USER
$env:DB_PASSWORD = $env:LOAN_TEST_DB_PASSWORD

Set-Location backend
.\mvnw.cmd test
```

Integration classes are enabled by `LOAN_TEST_DB_URL`. Without it, those tests are skipped. Reports are written to `backend/target/surefire-reports/`. These tests create fictional records, so keep the test variables scoped to this terminal and use a fresh schema for future runs.

**Regression verification.** All 93 Maven tests passed across 15 suites against isolated MySQL, with no failures, errors or skips. Five new tests in `LoanSubmissionIntegrationTest` cover JSON draft requests, customer limits and registration dates. The production build passed. Chrome verified both roles, approval, form download, payout, automatic EXIT, all twelve report variants, the local favicon and CSV downloads. Earlier checks covered restart persistence, scheduled reviews and responsive layouts. The Test Case Document records 85 scenarios, including seven regression checks (REG-01 to REG-07).

## Submission documents

- [Design Document](docs/Design_Document.pdf)
- [ER Diagram](docs/ER_Diagram.pdf)
- [Test Case Document](docs/Test_Case_Document.pdf)

## Troubleshooting

| Symptom | Check |
| --- | --- |
| Missing `DB_PASSWORD` | Set it in the shell or IDE configuration that launches Spring Boot. Restart from that environment. |
| Missing or invalid `JWT_SECRET` | Set the Base64 output of the 32-byte generator above. Sign in again if the key changed. |
| MySQL connection failure | Check the MySQL service, host and port, selected schema, credentials and grants. |
| Port 8080 in use | Use `Get-NetTCPConnection -LocalPort 8080 -State Listen` to identify the listener. Stop only your old backend or configure a different backend port and update the frontend base URL. |
| Frontend cannot connect | Start Spring Boot, check `VITE_API_BASE_URL`, restart Vite after changing it, and open `http://localhost:5173`. |
| HTTP 401 | Sign in again and confirm that the token is attached to the request. |
| HTTP 403 | Sign in as ADMIN for restricted actions. |
| CSV download returns 404 | Restart Spring Boot if it was running before the endpoint was compiled. If the restarted endpoint still returns 404, confirm the business date and run the overdue utility to generate that date's export. |
| Generated files in an unexpected folder | Run with `backend/` as the working directory and check any CSV directory override. |
| No pending reviews | A header-only CSV is valid. Review records must currently be in `UNDER_REVIEW` to appear in the export. |

## Limitations

- Payout and core banking are simulated, and documents are stored locally. Browser session storage is readable by scripts on the same origin, and the application uses no refresh token.
