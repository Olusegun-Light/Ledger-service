package com.olusegunlight.ledger.outbox.service;

import com.olusegunlight.ledger.outbox.config.OutboxProperties;
import com.olusegunlight.ledger.outbox.entity.OutboxMessage;
import com.olusegunlight.ledger.outbox.repository.OutboxMessageRepository;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class OutboxRelay {

    public static final String EVENT_TYPE_HEADER = "event-type";

    private final OutboxMessageRepository messages;
    private final KafkaTemplate<String, String> kafka;
    private final OutboxProperties properties;

    public OutboxRelay(OutboxMessageRepository messages, KafkaTemplate<String, String> kafka,
                       OutboxProperties properties) {
        this.messages = messages;
        this.kafka = kafka;
        this.properties = properties;
    }

    @Transactional
    public int publishPending() {
        List<OutboxMessage> batch = messages.lockUnpublished(properties.batchSize());
        for (OutboxMessage message : batch) {
            ProducerRecord<String, String> record =
                    new ProducerRecord<>(message.getEventType(), message.getEntryId(), message.getPayload());
            record.headers().add(EVENT_TYPE_HEADER, message.getEventType().getBytes(StandardCharsets.UTF_8));
            kafka.send(record)
                    .orTimeout(properties.sendTimeout().toMillis(), TimeUnit.MILLISECONDS)
                    .join();
            message.markPublished(Instant.now());
        }
        return batch.size();
    }
}
