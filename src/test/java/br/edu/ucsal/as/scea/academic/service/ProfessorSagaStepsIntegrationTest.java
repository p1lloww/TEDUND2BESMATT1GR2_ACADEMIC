package br.edu.ucsal.as.scea.academic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.edu.ucsal.as.scea.TestcontainersConfiguration;
import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionRepository;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateProfessorRequest;
import br.edu.ucsal.as.scea.shared.audit.AuditEvent;
import br.edu.ucsal.as.scea.shared.audit.OperationType;
import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Each step of the professor in the sagas followed by its compensation, as the orchestrator will run them
 * when the account step fails (EST-05, D55), against a real PostgreSQL and real commits. The audit events
 * are captured: the log of the step stays and the compensation adds its own.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, ProfessorSagaStepsIntegrationTest.AuditCapture.class})
class ProfessorSagaStepsIntegrationTest {

    private static final UUID ADMIN = UUID.randomUUID();

    @Autowired
    private ProfessorService service;
    @Autowired
    private ProfessorRepository professors;
    @Autowired
    private AcademicCenterRepository centers;
    @Autowired
    private InstitutionRepository institutions;
    @Autowired
    private AuditCapture audit;

    /** The reads of the accounts go to the identity-service (EST-04), which is not up in this test. */
    @MockitoBean
    private AccountsApi accounts;
    @Autowired
    private JdbcTemplate jdbc;

    private AcademicCenter center;
    private String suffix;

    @BeforeEach
    void center() {
        suffix = UUID.randomUUID().toString().substring(0, 6);
        Institution institution = institutions.saveAndFlush(new Institution("S" + suffix, "IES Saga " + suffix,
                "ies" + suffix + "@ucsal.br", "7132038000", LocalDate.now()));
        center = centers.saveAndFlush(new AcademicCenter(institution, "CA Saga " + suffix, "ca" + suffix + "@ucsal.br",
                "7132038100", LocalDate.now()));
        audit.events.clear();
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from scea.academic_professor_status_history");
        professors.deleteAll();
        centers.deleteAll();
        institutions.deleteAll();
    }

    /** ORQ-02 with the account refused: the professor disappears, both log entries stay. */
    @Test
    void registrationThenUndo() {
        ProfessorResponse ana = service.register(ADMIN, request("ana"));
        assertThat(professors.existsById(ana.id())).isTrue();

        service.removeAfterFailedRegistration(ADMIN, ana.id());

        assertThat(professors.existsById(ana.id())).isFalse();
        assertThat(audit.events).extracting(AuditEvent::operationType)
                .containsExactly(OperationType.CREATE, OperationType.UPDATE);
        assertThat(audit.events.getLast().newValues()).containsEntry("status", "REMOVED");
    }

    /** ORQ-03 with the new login refused: the saga writes the data before back (the whole edition is undone). */
    @Test
    void editionThenWriteTheDataBeforeBack() {
        ProfessorResponse bia = service.register(ADMIN, request("bia"));

        service.update(ADMIN, bia.id(), new UpdateProfessorRequest(
                bia.registrationNumber(), "Bia Nova", "bia.nova" + suffix + "@ucsal.br", bia.phone()));
        service.update(ADMIN, bia.id(), new UpdateProfessorRequest(
                bia.registrationNumber(), bia.fullName(), bia.email(), bia.phone()));

        var saved = professors.findById(bia.id()).orElseThrow();
        assertThat(saved.getEmail()).isEqualTo(bia.email());
        assertThat(saved.getFullName()).isEqualTo(bia.fullName());
        assertThat(audit.events).extracting(AuditEvent::operationType)
                .containsExactly(OperationType.CREATE, OperationType.UPDATE, OperationType.UPDATE);
    }

    /** ORQ-04 with the account not blocked: active again, the history keeps both entries (RF018). */
    @Test
    void deactivationThenReactivate() {
        ProfessorResponse caio = service.register(ADMIN, request("caio"));
        service.deactivate(ADMIN, caio.id(), "Afastamento");

        ProfessorResponse reactivated = service.reactivate(ADMIN, caio.id());

        assertThat(reactivated.status()).isEqualTo(RegistrationStatus.ACTIVE);
        assertThat(service.get(caio.id()).statusHistory()).extracting(entry -> entry.status())
                .containsExactly(RegistrationStatus.ACTIVE, RegistrationStatus.INACTIVE);
        assertThat(audit.events).extracting(AuditEvent::operationType)
                .containsExactly(OperationType.CREATE, OperationType.DEACTIVATE, OperationType.UPDATE);
        // Once it has a history, it can no longer be removed as a failed registration.
        assertThatThrownBy(() -> service.removeAfterFailedRegistration(ADMIN, caio.id()))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(professors.existsById(caio.id())).isTrue();
    }

    private CreateProfessorRequest request(String name) {
        return new CreateProfessorRequest(center.getId(), "M-" + name + suffix, name + " Saga",
                name + suffix + "@ucsal.br", "71999990000");
    }

    /** Listens to the audit events as the outbox will (EST-06), to check what each step logs. */
    @TestConfiguration
    static class AuditCapture {
        final List<AuditEvent> events = new ArrayList<>();

        @EventListener
        void on(AuditEvent event) {
            events.add(event);
        }
    }
}
