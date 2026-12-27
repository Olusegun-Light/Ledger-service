package com.olusegunlight.ledger.outbox.repository;

import com.olusegunlight.ledger.outbox.entity.OutboxMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OutboxMessageRepository extends JpaRepository<OutboxMessage, Long> {

    List<OutboxMessage> findByEntryId(String entryId);
}
