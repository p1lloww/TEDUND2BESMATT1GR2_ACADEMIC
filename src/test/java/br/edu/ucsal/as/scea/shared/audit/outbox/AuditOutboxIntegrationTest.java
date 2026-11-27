package br.edu.ucsal.as.scea.shared.audit.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import br.edu.ucsal.as.scea.TestcontainersConfiguration;
import br.edu.ucsal.as.scea.academic.service.InstitutionService;
import br.edu.ucsal.as.scea.academic.service.dto.CreateInstitutionRequest;
import br.edu.ucsal.as.scea.shared.exception.ConflictException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The outbox end to end (EST-06, D08, D48) with a real PostgreSQL and RabbitMQ: the event is written with the
 * operation, published on scea.audit in the format of the AUD-02 and marked as sent only when a queue took it.
 * A test queue stands in for the audit-service; the scheduled task runs every 200 ms.
 */
@SpringBootTest(properties = "scea.audit.outbox.delay=PT0.2S")
@Import(TestcontainersConfiguration.class)
class AuditOutboxIntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final String TEST_QUEUE = "test.audit.events";
    private static final UUID ADMIN = UUID.randomUUID();

    @Autowired
    private InstitutionService institutions;
    @Autowired
    private AmqpAdmin admin;
    @Autowired
    private RabbitTemplate rabbit;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JsonMapper json;

    private final TopicExchange exchange = new TopicExchange(AuditOutboxPublisher.EXCHANGE, true, false);
    // Durable: RabbitMQ 4 no longer accepts transient queues that are not exclusive.
    private final Queue queue = new Queue(TEST_QUEUE, true);

    @BeforeEach
    void audit() {
        admin.declareExchange(exchange);
        admin.declareQueue(queue);
        admin.declareBinding(BindingBuilder.bind(queue).to(exchange).with("#"));
        admin.purgeQueue(TEST_QUEUE, false);
    }

    @AfterEach
    void clean() {
        admin.declareQueue(queue);
        admin.declareBinding(BindingBuilder.bind(queue).to(exchange).with("#"));
        await().atMost(WAIT).until(() -> pending() == 0);
        admin.purgeQueue(TEST_QUEUE, false);
    }

    @Test
    void operationWritesTheEventAndThePublisherSendsItInTheFormatOfTheAuditService() {
        String acronym = acronym();

        UUID institution = institutions.create(ADMIN, request(acronym)).id();

        // D08: the event is in the outbox with the operation.
        UUID eventId = jdbc.queryForObject("select id from scea.audit_outbox where payload->>'entityId' = ?",
                UUID.class, institution.toString());
        Message message = await().atMost(WAIT).until(() -> rabbit.receive(TEST_QUEUE), received -> received != null);
        JsonNode event = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
        assertThat(message.getMessageProperties().getReceivedRoutingKey()).isEqualTo("academic.Institution");
        assertThat(message.getMessageProperties().getContentType()).isEqualTo("application/json");
        assertThat(event.get("eventId").asString()).isEqualTo(eventId.toString());
        assertThat(event.get("source").asString()).isEqualTo("academic-service");
        assertThat(event.get("userId").asString()).isEqualTo(ADMIN.toString());
        assertThat(event.get("operationType").asString()).isEqualTo("CREATE");
        assertThat(event.get("entityType").asString()).isEqualTo("Institution");
        assertThat(event.get("entityId").asString()).isEqualTo(institution.toString());
        assertThat(event.get("occurredAt").asString()).endsWith("Z");
        assertThat(event.get("newValues").get("acronym").asString()).isEqualTo(acronym);
        await().atMost(WAIT).until(() -> sentAt(eventId) != null);
    }

    /** D08 the other way round: an operation that does not happen leaves no event behind. */
    @Test
    void refusedOperationLeavesNoEvent() {
        String acronym = acronym();
        institutions.create(ADMIN, request(acronym));
        long before = total();

        assertThatThrownBy(() -> institutions.create(ADMIN, request(acronym))).isInstanceOf(ConflictException.class);

        assertThat(total()).isEqualTo(before);
    }

    /**
     * No queue bound to scea.audit (e.g. the audit-service never started): the event is not taken as sent and is
     * not lost; when a queue appears, it goes.
     */
    @Test
    void eventWithoutAQueueWaitsUntilThereIsOne() throws Exception {
        admin.deleteQueue(TEST_QUEUE);

        UUID institution = institutions.create(ADMIN, request(acronym())).id();
        UUID eventId = jdbc.queryForObject("select id from scea.audit_outbox where payload->>'entityId' = ?",
                UUID.class, institution.toString());
        Thread.sleep(1500); // several rounds of the task
        assertThat(sentAt(eventId)).isNull();

        admin.declareQueue(queue);
        admin.declareBinding(BindingBuilder.bind(queue).to(exchange).with("#"));
        await().atMost(WAIT).until(() -> sentAt(eventId) != null);
        assertThat(rabbit.receive(TEST_QUEUE, 2000)).isNotNull();
    }

    private static CreateInstitutionRequest request(String acronym) {
        return new CreateInstitutionRequest(acronym, "IES da outbox " + acronym, acronym.toLowerCase() + "@ucsal.br",
                "7132038000", null);
    }

    private static String acronym() {
        return "OB" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private java.time.Instant sentAt(UUID eventId) {
        return jdbc.queryForObject("select sent_at from scea.audit_outbox where id = ?", java.time.Instant.class, eventId);
    }

    private long pending() {
        return jdbc.queryForObject("select count(*) from scea.audit_outbox where sent_at is null", Long.class);
    }

    private long total() {
        return jdbc.queryForObject("select count(*) from scea.audit_outbox", Long.class);
    }
}
