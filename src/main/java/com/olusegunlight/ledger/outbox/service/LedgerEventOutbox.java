package com.olusegunlight.ledger.outbox.service;

import com.olusegunlight.ledger.domain.JournalEntry;
import com.olusegunlight.ledger.outbox.entity.OutboxMessage;
import com.olusegunlight.ledger.outbox.event.LedgerEntryPosted;
import com.olusegunlight.ledger.outbox.repository.OutboxMessageRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;

@Component
public class LedgerEventOutbox {

    private final OutboxMessageRepository messages;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public LedgerEventOutbox(OutboxMessageRepository messages) {
        this.messages = messages;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPosted(JournalEntry entry, Instant postedAt) {
        String payload = jsonMapper.writeValueAsString(LedgerEntryPosted.from(entry, postedAt));
        messages.save(new OutboxMessage(entry.id(), LedgerEntryPosted.TYPE, payload, postedAt));
    }
}
