package com.olusegunlight.ledger.idempotency.repository;

import com.olusegunlight.ledger.idempotency.entity.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, String> {
    @Modifying
    @Query(value = """
            insert into idempotency_keys (idempotency_key, request_hash)
            values (:key, :requestHash)
            on conflict (idempotency_key) do nothing
            """, nativeQuery = true)
    int claim(String key, String requestHash);
}
