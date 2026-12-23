# Restart semantics

How `ledger-batch` decides between resuming a run, starting a new one, or failing fast.

## Job instances and identifying parameters

`JobLauncherApplicationRunner` turns positional command-line arguments of the form `key=value`
into identifying `JobParameters`. For this job the practical parameter is `run.id`:

```bash
java -jar target/ledger-batch-0.1.0-SNAPSHOT.jar --ledger.input.file=file:/data/ledger.csv run.id=20261223
```

- Same `run.id`, no completed execution yet: Spring Batch resumes the failed `JobInstance`.
- Same `run.id`, instance already `COMPLETED`: startup fails with
  `JobInstanceAlreadyCompleteException`; pick a new `run.id`.
- New `run.id`: new `JobInstance` from the start of the file.

Spring properties passed with `--` (such as `--ledger.input.file` or
`--spring.profiles.active`) configure the application but are not job parameters, so changing
only those does not create a new instance.

## Checkpointing

The Spring Batch metadata tables live in the same persistent H2 database as `ledger_record`
(`spring.batch.jdbc.initialize-schema=always`). After each successful item write, the step
execution context stores the reader position. On restart the reader skips to that position and
continues; already committed rows are not read again.

Because the step is fault-tolerant, it commits item by item rather than once per chunk.
`ledger.chunk-size` controls how many rows are read into a chunk, not the transaction boundary.

## Failure handling

| Failure | Result | Restart behavior |
| --- | --- | --- |
| Malformed row | `FlatFileParseException` skipped, counted against `ledger.skip-limit` | Skipped rows count as processed and are **not** retried |
| Skip limit exceeded | Step and job `FAILED` | Resumes at the row after the last committed item |
| Duplicate `external_id` | Unique constraint violation, job `FAILED` | Resumes at the last committed item; remove or fix the duplicate first |
| Database unavailable | Job `FAILED` | Resumes at the last committed item once the database is back |

## Retry profile

Dirty exports that legitimately contain many bad rows can run with the `retry` profile:

```bash
java -jar target/ledger-batch-0.1.0-SNAPSHOT.jar --spring.profiles.active=retry --ledger.input.file=file:/data/dirty.csv run.id=20261224
```

`src/main/resources/config/application-retry.properties` raises `ledger.skip-limit` to 50 and
`ledger.chunk-size` to 250. Everything else, including restart behavior, is unchanged.
