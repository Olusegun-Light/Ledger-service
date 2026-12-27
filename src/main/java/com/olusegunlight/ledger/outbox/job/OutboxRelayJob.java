package com.olusegunlight.ledger.outbox.job;

import com.olusegunlight.ledger.outbox.config.OutboxProperties;
import com.olusegunlight.ledger.outbox.service.OutboxRelay;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty("ledger.outbox.relay-enabled")
public class OutboxRelayJob {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayJob.class);

    private final OutboxRelay relay;
    private final OutboxProperties properties;

    public OutboxRelayJob(OutboxRelay relay, OutboxProperties properties) {
        this.relay = relay;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${ledger.outbox.poll-interval}")
    public void run() {
        try {
            int published;
            do {
                published = relay.publishPending();
            } while (published == properties.batchSize());
        } catch (RuntimeException e) {
            log.warn("Outbox relay stopped this round, will retry: {}", e.getMessage());
        }
    }
}
