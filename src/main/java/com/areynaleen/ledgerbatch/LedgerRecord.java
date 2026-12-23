package com.areynaleen.ledgerbatch;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(
        name = "ledger_record",
        uniqueConstraints = @UniqueConstraint(name = "uk_ledger_record_external_id", columnNames = "external_id")
)
public class LedgerRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "external_id", nullable = false, length = 64)
    private String externalId;

    @Column(name = "account_id", nullable = false, length = 64)
    private String accountId;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "booked_on", nullable = false)
    private LocalDate bookedOn;

    protected LedgerRecord() {
        // Required by JPA.
    }

    public LedgerRecord(String externalId, String accountId, BigDecimal amount, String currency, LocalDate bookedOn) {
        this.externalId = externalId;
        this.accountId = accountId;
        this.amount = amount;
        this.currency = currency;
        this.bookedOn = bookedOn;
    }

    public Long getId() {
        return id;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getAccountId() {
        return accountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDate getBookedOn() {
        return bookedOn;
    }
}
