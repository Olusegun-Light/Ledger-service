package com.olusegunlight.ledger.outbox.service;

import com.olusegunlight.ledger.outbox.config.OutboxProperties;
import com.olusegunlight.ledger.outbox.entity.OutboxMessage;
import com.olusegunlight.ledger.outbox.repository.OutboxMessageRepository;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class OutboxRelay {

    private final OutboxMessageRepository messages;
    private final KafkaTemplate<String, String> kafka;
    private final OutboxProperties properties;

    public OutboxRelay(OutboxMessageRepository messages, KafkaTemplate<String, String> kafka, OutboxProperties properties) {
        this.messages = messages;
        this.kafka = kafka;
        this.properties = properties;
    }

    @Transactional
    public int publishPending() {
        List<OutboxMessage> batch = messages.lockUnpublished(properties.batchSize());
        for (OutboxMessage message : batch) {
            kafka.send(message.getEventType(), message.getEntryId(),
                    message.getPayload()).orTimeout(properties.sendTimeout().toMillis(), TimeUnit.MILLISECONDS).join();
            message.markPublished(Instant.now());
        }
        return batch.size();
    }
}
