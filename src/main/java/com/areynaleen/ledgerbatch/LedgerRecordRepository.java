package com.areynaleen.ledgerbatch;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LedgerRecordRepository extends JpaRepository<LedgerRecord, Long> {

    Optional<LedgerRecord> findByExternalId(String externalId);
}
