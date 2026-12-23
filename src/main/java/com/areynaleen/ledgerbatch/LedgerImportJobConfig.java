package com.areynaleen.ledgerbatch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.ItemWriter;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.FlatFileParseException;
import org.springframework.batch.item.file.transform.DelimitedLineTokenizer;
import org.springframework.batch.item.file.transform.FieldSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;

@Configuration
public class LedgerImportJobConfig {

    private static final Logger log = LoggerFactory.getLogger(LedgerImportJobConfig.class);

    @Bean
    public FlatFileItemReader<LedgerRecord> ledgerReader(@Value("${ledger.input.file}") Resource inputFile) {
        DelimitedLineTokenizer tokenizer = new DelimitedLineTokenizer();
        tokenizer.setNames("externalId", "accountId", "amount", "currency", "bookedOn");

        FlatFileItemReader<LedgerRecord> reader = new FlatFileItemReader<>();
        reader.setName("ledgerReader");
        reader.setResource(inputFile);
        reader.setLinesToSkip(1);
        reader.setSkippedLinesCallback(header -> log.debug("Skipping header line: {}", header));
        reader.setLineMapper((line, lineNumber) -> toRecord(tokenizer.tokenize(line), lineNumber));
        return reader;
    }

    @Bean
    public ItemWriter<LedgerRecord> ledgerWriter(LedgerRecordRepository repository) {
        return chunk -> repository.saveAll(chunk.getItems());
    }

    @Bean
    public Step ledgerImportStep(JobRepository jobRepository,
                                 PlatformTransactionManager transactionManager,
                                 FlatFileItemReader<LedgerRecord> ledgerReader,
                                 ItemWriter<LedgerRecord> ledgerWriter,
                                 @Value("${ledger.chunk-size:100}") int chunkSize,
                                 @Value("${ledger.skip-limit:10}") int skipLimit) {
        return new StepBuilder("ledgerImportStep", jobRepository)
                .<LedgerRecord, LedgerRecord>chunk(chunkSize, transactionManager)
                .reader(ledgerReader)
                .writer(ledgerWriter)
                .faultTolerant()
                .skip(FlatFileParseException.class)
                .skipLimit(skipLimit)
                .build();
    }

    @Bean
    public Job ledgerImportJob(JobRepository jobRepository, Step ledgerImportStep) {
        return new JobBuilder("ledgerImportJob", jobRepository)
                .start(ledgerImportStep)
                .build();
    }

    private static LedgerRecord toRecord(FieldSet fieldSet, int lineNumber) {
        if (fieldSet.getFieldCount() != 5) {
            throw new IllegalArgumentException(
                    "Line " + lineNumber + ": expected 5 columns but found " + fieldSet.getFieldCount());
        }
        String externalId = fieldSet.readString(0).trim();
        String accountId = fieldSet.readString(1).trim();
        String amountText = fieldSet.readString(2).trim();
        String currency = fieldSet.readString(3).trim().toUpperCase(Locale.ROOT);
        String bookedOnText = fieldSet.readString(4).trim();

        if (externalId.isEmpty() || accountId.isEmpty()) {
            throw new IllegalArgumentException("Line " + lineNumber + ": externalId and accountId are required");
        }
        if (currency.length() != 3) {
            throw new IllegalArgumentException("Line " + lineNumber + ": currency must be a 3-letter ISO code");
        }
        try {
            return new LedgerRecord(externalId, accountId, new BigDecimal(amountText), currency,
                    LocalDate.parse(bookedOnText));
        } catch (NumberFormatException | DateTimeParseException ex) {
            throw new IllegalArgumentException("Line " + lineNumber + ": invalid amount or bookedOn value", ex);
        }
    }
}
