package com.olusegunlight.ledger.outbox.config;

import com.olusegunlight.ledger.outbox.event.LedgerEntryPosted;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxConfig {

    @Bean
    NewTopic ledgerEntryPostedTopic() {
        return TopicBuilder.name(LedgerEntryPosted.TYPE)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
