package com.olusegunlight.ledger.outbox;

import com.olusegunlight.ledger.KafkaTestcontainersConfiguration;
import com.olusegunlight.ledger.TestcontainersConfiguration;
import com.olusegunlight.ledger.account.service.AccountService;
import com.olusegunlight.ledger.outbox.event.LedgerEntryPosted;
import com.olusegunlight.ledger.outbox.repository.OutboxMessageRepository;
import com.olusegunlight.ledger.outbox.service.OutboxRelay;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.kafka.admin.auto-create=true")
@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
class OutboxRelayTest {

    @Autowired
    AccountService accountService;

    @Autowired
    OutboxRelay relay;

    @Autowired
    OutboxMessageRepository messages;

    @Autowired
    KafkaContainer kafkaContainer;

    private Consumer<String, String> consumer;

    @BeforeEach
    void subscribe() {
        relay.publishPending();
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaContainer.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "outbox-relay-test",
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");
        consumer = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new StringDeserializer())
                .createConsumer();
        consumer.subscribe(List.of(LedgerEntryPosted.TYPE));
        KafkaTestUtils.getRecords(consumer, Duration.ofSeconds(2));
    }

    @AfterEach
    void close() {
        consumer.close();
    }

    @Test
    void pendingEventsArePublishedKeyedByEntryAndMarkedAsSent() {
        accountService.openWallet("relay-a", "Relay A");
        accountService.deposit("wallet:relay-a", "2500.00", "FLW-RELAY-1");

        int published = relay.publishPending();

        assertThat(published).isEqualTo(1);
        ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(consumer, LedgerEntryPosted.TYPE,
                Duration.ofSeconds(10));
        LedgerEntryPosted event = JsonMapper.builder().build().readValue(record.value(), LedgerEntryPosted.class);
        assertThat(record.key()).isEqualTo(event.entryId());
        assertThat(event.reference()).isEqualTo("FLW-RELAY-1");
        assertThat(new String(record.headers().lastHeader(OutboxRelay.EVENT_TYPE_HEADER).value(),
                StandardCharsets.UTF_8)).isEqualTo(LedgerEntryPosted.TYPE);
        assertThat(messages.findByEntryId(event.entryId()))
                .singleElement()
                .satisfies(message -> assertThat(message.getPublishedAt()).isNotNull());
    }

    @Test
    void publishedEventsAreNotSentAgain() {
        accountService.openWallet("relay-b", "Relay B");
        accountService.deposit("wallet:relay-b", "100.00", "FLW-RELAY-2");
        relay.publishPending();

        assertThat(relay.publishPending()).isZero();
        ConsumerRecords<String, String> records = KafkaTestUtils.getRecords(consumer, Duration.ofSeconds(5));
        List<String> keys = new ArrayList<>();
        records.forEach(record -> keys.add(record.key()));
        assertThat(keys).hasSize(1);
    }

    @Test
    void theTopicIsCreatedWithThreePartitions() throws Exception {
        try (AdminClient admin = AdminClient.create(
                Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaContainer.getBootstrapServers()))) {
            TopicDescription topic = admin.describeTopics(List.of(LedgerEntryPosted.TYPE))
                    .allTopicNames().get().get(LedgerEntryPosted.TYPE);

            assertThat(topic.partitions()).hasSize(3);
        }
    }
}
