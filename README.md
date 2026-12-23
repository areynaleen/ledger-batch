# ledger-batch

A small Spring Batch job that imports ledger CSV exports into a relational database with
checkpointed steps, so a failed run can be restarted where it stopped instead of starting over.

## What and why

Ledger exports often arrive as plain CSV files and are large enough that a failure halfway
through (bad row, database restart) should not force a full reload. This project keeps the
Spring Batch metadata tables in the same file-backed H2 database as the ledger rows:

- each chunk is committed together with the step execution context, so the next run resumes
  from the last committed chunk;
- malformed rows are skipped up to a configurable budget instead of aborting the whole import;
- a new `--run.id` starts a fresh job instance, while re-running with the same parameters
  resumes the failed one.

JPA maps `LedgerRecord` to the `ledger_record` table; Spring Batch owns the `BATCH_*` metadata
tables.

## Requirements

- Java 21
- Maven 3.9+

## Install and build

```bash
mvn -DskipTests package
```

The `target/ledger-batch-0.1.0-SNAPSHOT.jar` is an executable Spring Boot jar.

## Usage

Run with the bundled sample file (`sample/ledger.csv`):

```bash
mvn spring-boot:run -Dspring-boot.run.arguments="run.id=20261223"
```

Import another file:

```bash
mvn spring-boot:run -Dspring-boot.run.arguments="--ledger.input.file=file:/abs/path/ledger.csv run.id=20261224"
```

Or from the packaged jar:

```bash
java -jar target/ledger-batch-0.1.0-SNAPSHOT.jar --ledger.input.file=file:./sample/ledger.csv run.id=20261223
```

Job parameters are passed as positional `key=value` arguments (`run.id=...`), which is what
`JobLauncherApplicationRunner` turns into identifying `JobParameters`. `--key=value` options
override Spring properties (for example `--ledger.input.file=...`) but do not become job
parameters.

CSV format: a header line followed by `externalId,accountId,amount,currency,bookedOn`
(ISO-8601 date, 3-letter currency code). `external_id` is unique.

### Configuration

| Property | Default | Meaning |
| --- | --- | --- |
| `ledger.input.file` | `file:./sample/ledger.csv` | CSV resource to import |
| `ledger.chunk-size` | `100` | Rows read per chunk (fault-tolerant steps commit item by item) |
| `ledger.skip-limit` | `10` | Malformed rows tolerated before the step fails |
| `spring.datasource.url` | `jdbc:h2:file:./data/ledgerdb` | Database holding job metadata and ledger rows |
| `spring.batch.job.name` | `ledgerImportJob` | Job launched on startup |

### Run profiles

- **default**: H2 in `./data/ledgerdb`, chunk size 100, skip limit 10.
- **`retry`**: higher skip budget and larger chunks for dirty exports
  (see `src/main/resources/config/application-retry.properties` on the feature branch).
  Activate with `--spring.profiles.active=retry`.

### Failure handling and restart

- A malformed row fails validation in the line mapper and `FlatFileItemReader` wraps it in a
  `FlatFileParseException`. The step skips it while under `ledger.skip-limit`; each skipped row
  counts toward the budget, and the skip is recorded in the step execution context.
- Exceeding the skip budget, a database failure, or a duplicate `external_id` violating the
  unique constraint fails the step. Rows already committed and the reader position stay in
  `BATCH_STEP_EXECUTION_CONTEXT`.
- Re-running with the **same** job parameters restarts the failed `JobInstance` from the row
  after the last committed item. Skipped rows are treated as processed, so a row skipped before
  the failure is not retried on restart; fix rows ahead of the failure point, or load a corrected
  export under a new `run.id` (already imported `external_id` values would violate the unique
  constraint).
- Re-running with parameters of a **completed** instance fails fast with
  `JobInstanceAlreadyCompleteException` ("change the parameters"). Use a new `run.id` to import
  again.

Example of a resumed run:

```bash
# First attempt: 2 good rows, then a malformed row, then a duplicate external_id (fails)
java -jar target/ledger-batch-0.1.0-SNAPSHOT.jar --ledger.input.file=file:/data/ledger.csv run.id=20261223
# Fix the cause in the file, then restart the same instance with the same run.id
java -jar target/ledger-batch-0.1.0-SNAPSHOT.jar --ledger.input.file=file:/data/ledger.csv run.id=20261223
```

## Layout

```
ledger-batch/
├── pom.xml
├── sample/ledger.csv                         # small import sample
├── src/main/java/com/areynaleen/ledgerbatch/
│   ├── LedgerBatchApplication.java           # Spring Boot entry point
│   ├── LedgerImportJobConfig.java            # reader, writer, step, job beans
│   ├── LedgerRecord.java                     # JPA entity (ledger_record table)
│   └── LedgerRecordRepository.java           # Spring Data JPA repository
└── src/main/resources/application.properties # datasource, batch schema init, defaults
```

## License

MIT — see [LICENSE](LICENSE).
