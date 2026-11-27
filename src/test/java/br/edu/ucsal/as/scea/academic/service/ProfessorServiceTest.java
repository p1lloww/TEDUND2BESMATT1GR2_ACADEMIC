package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.shared.web.PageResponse;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.PageImpl;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorStatusResponse;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdatedProfessorResponse;
import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import br.edu.ucsal.as.scea.shared.audit.AuditEvent;
import br.edu.ucsal.as.scea.shared.audit.OperationType;
import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import br.edu.ucsal.as.scea.shared.exception.ConflictException;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Use cases of the professor (EST-04, EST-05) with the repositories and the Identity API replaced by mocks:
 * no database. The changes touch only the professor: the account is a step of the sagas of the orchestrator
 * (ORQ-02 to ORQ-04), which call the compensations tested here. The rules kept by the entity itself are
 * tested in {@code ProfessorTest}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ProfessorServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Bahia");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);
    private static final Instant NOW = TODAY.atTime(10, 0).atZone(ZONE).toInstant();
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();

    @Mock
    private ProfessorRepository professors;
    @Mock
    private AcademicCenterRepository centers;
    @Mock
    private AccountsApi accounts;
    @Mock
    private ApplicationEventPublisher events;
    private ProfessorService service;
    private Institution ucsal;
    private AcademicCenter ccet;

    @BeforeEach
    void setUp() {
        service = new ProfessorService(professors, centers, accounts, events, Clock.fixed(NOW, ZONE));
        when(professors.saveAndFlush(any())).thenAnswer(call -> withId(call.getArgument(0)));
        when(accounts.findAccountIds(any())).thenReturn(Map.of());

        ucsal = withId(new Institution("UCSal", "Universidade Católica do Salvador",
                "contato@ucsal.br", "7132038000", TODAY.minusYears(1)));
        ccet = existingCenter("CCET");
    }

    // ---------------------------------------------------------------- register (RF015, step of ORQ-02)

    @Test
    void registerSavesAnActiveProfessorTodayWithoutTouchingTheAccount() {
        ProfessorResponse professor = service.register(ADMIN, createRequest(ccet.getId(), "M-1", "ana@ucsal.br"));

        assertThat(professor.status()).isEqualTo(RegistrationStatus.ACTIVE);
        assertThat(professor.registeredAt()).isEqualTo(TODAY);
        assertThat(professor.centerId()).isEqualTo(ccet.getId());
        assertThat(professor.centerName()).isEqualTo("CCET");
        assertThat(professor.statusHistory()).isEmpty();
        // The account is the next step of the saga ORQ-02, in the identity-service (D53).
        assertThat(professor.accountId()).isNull();
        verifyNoInteractions(accounts);
    }

    @Test
    void registerPublishesTheAuditEventWithTheAdministrator() {
        service.register(ADMIN, createRequest(ccet.getId(), "M-1", "ana@ucsal.br"));

        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.userId()).isEqualTo(ADMIN);
        assertThat(event.occurredAt()).isEqualTo(NOW);
        assertThat(event.operationType()).isEqualTo(OperationType.CREATE);
        assertThat(event.entityType()).isEqualTo("Professor");
        assertThat(event.oldValues()).isEmpty();
        assertThat(event.newValues())
                .containsEntry("registrationNumber", "M-1")
                .containsEntry("email", "ana@ucsal.br")
                .containsEntry("centerId", ccet.getId().toString())
                .containsEntry("status", "ACTIVE");
    }

    @Test
    void registerRefusesUnknownCenter() {
        assertThatThrownBy(() -> service.register(ADMIN, createRequest(UUID.randomUUID(), "M-1", "ana@ucsal.br")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("CA não encontrado.");
    }

    @Test
    void registerRefusesInactiveCenter() {
        // RN008: an inactive CA does not receive new professors.
        ccet.deactivate();

        assertThatThrownBy(() -> service.register(ADMIN, createRequest(ccet.getId(), "M-1", "ana@ucsal.br")))
                .isInstanceOf(BusinessRuleException.class);
        verify(professors, never()).saveAndFlush(any());
    }

    @Test
    void registerRefusesEmailAlreadyUsedIgnoringCase() {
        // RN027: the repository compares lower(email); the service passes the address without spaces.
        when(professors.existsByEmailIgnoreCase("Ana@UCSal.br")).thenReturn(true);

        assertThatThrownBy(() -> service.register(ADMIN, createRequest(ccet.getId(), "M-1", " Ana@UCSal.br ")))
                .isInstanceOf(ConflictException.class)
                .extracting("field").isEqualTo("email");
        verify(professors, never()).saveAndFlush(any());
    }

    @Test
    void registerRefusesRegistrationNumberAlreadyUsed() {
        when(professors.existsByRegistrationNumber("M-1")).thenReturn(true);

        assertThatThrownBy(() -> service.register(ADMIN, createRequest(ccet.getId(), "M-1", "ana@ucsal.br")))
                .isInstanceOf(ConflictException.class)
                .extracting("field").isEqualTo("registrationNumber");
    }

    // ---------------------------------------------------------------- remove after failed registration (ORQ-02)

    @Test
    void removeAfterFailedRegistrationDeletesTheProfessorAndLogsIt() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");

        service.removeAfterFailedRegistration(ADMIN, ana.getId());

        verify(professors).delete(ana);
        // D08, D55: the CREATE entry stays in the log; this new one says the registration was undone.
        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.operationType()).isEqualTo(OperationType.UPDATE);
        assertThat(event.entityId()).isEqualTo(ana.getId());
        assertThat(event.oldValues()).containsEntry("email", "ana@ucsal.br");
        assertThat(event.newValues()).containsEntry("status", "REMOVED")
                .containsEntry("reason", ProfessorService.REGISTRATION_UNDONE);
    }

    @Test
    void removeRefusesAProfessorWithHistory() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        ana.deactivate("Afastamento", ADMIN, NOW);

        assertThatThrownBy(() -> service.removeAfterFailedRegistration(ADMIN, ana.getId()))
                .isInstanceOf(BusinessRuleException.class);
        verify(professors, never()).delete(any(Professor.class));
    }

    @Test
    void removeRefusesACoordinator() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        when(professors.hasCoordination(ana.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.removeAfterFailedRegistration(ADMIN, ana.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O docente coordena ou coordenou um CA ou curso e não pode ser removido.");
        verify(professors, never()).delete(any(Professor.class));
        verify(events, never()).publishEvent(any());
    }

    // ---------------------------------------------------------------- update (RF016)

    @Test
    void updateChangesTheDataAndAnswersThePreviousEmail() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");

        UpdatedProfessorResponse response = service.update(ADMIN, ana.getId(),
                new UpdateProfessorRequest("M-10", "Ana Souza", " ana.souza@ucsal.br ", "71988880000"));

        assertThat(response.professor().registrationNumber()).isEqualTo("M-10");
        assertThat(response.professor().fullName()).isEqualTo("Ana Souza");
        assertThat(response.professor().email()).isEqualTo("ana.souza@ucsal.br");
        // ORQ-03 changes the login with it and restores it if the account refuses (D53).
        assertThat(response.previousEmail()).isEqualTo("ana@ucsal.br");
        verify(accounts, never()).updateLogin(any(), anyString());
    }

    @Test
    void updateRefusesEmailOfAnotherProfessor() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        when(professors.existsByEmailIgnoreCaseAndIdNot("bruno@ucsal.br", ana.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.update(ADMIN, ana.getId(),
                new UpdateProfessorRequest("M-1", "Ana", "bruno@ucsal.br", "71999990000")))
                .isInstanceOf(ConflictException.class)
                .extracting("field").isEqualTo("email");
        assertThat(ana.getEmail()).isEqualTo("ana@ucsal.br");
        verifyNoInteractions(accounts);
    }

    @Test
    void updateRefusesRegistrationNumberOfAnotherProfessor() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        when(professors.existsByRegistrationNumberAndIdNot("M-2", ana.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.update(ADMIN, ana.getId(),
                new UpdateProfessorRequest("M-2", "Ana", "ana@ucsal.br", "71999990000")))
                .isInstanceOf(ConflictException.class)
                .extracting("field").isEqualTo("registrationNumber");
    }

    // ---------------------------------------------------------------- restore e-mail (ORQ-03)

    @Test
    void restoreEmailGivesBackThePreviousOneAndLogsIt() {
        Professor ana = existingProfessor("M-1", "Ana", "ana.nova@ucsal.br");

        ProfessorResponse response = service.restoreEmail(ADMIN, ana.getId(), "ana@ucsal.br");

        assertThat(response.email()).isEqualTo("ana@ucsal.br");
        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.operationType()).isEqualTo(OperationType.UPDATE);
        assertThat(event.oldValues()).containsEntry("email", "ana.nova@ucsal.br");
        assertThat(event.newValues()).containsEntry("email", "ana@ucsal.br");
    }

    @Test
    void updatePublishesOldAndNewValues() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");

        service.update(ADMIN, ana.getId(), new UpdateProfessorRequest("M-1", "Ana", "ana.souza@ucsal.br", "71999990000"));

        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.userId()).isEqualTo(ADMIN);
        assertThat(event.operationType()).isEqualTo(OperationType.UPDATE);
        assertThat(event.entityId()).isEqualTo(ana.getId());
        assertThat(event.oldValues()).containsEntry("email", "ana@ucsal.br");
        assertThat(event.newValues()).containsEntry("email", "ana.souza@ucsal.br");
    }

    @Test
    void updateRefusesUnknownProfessor() {
        assertThatThrownBy(() -> service.update(ADMIN, UUID.randomUUID(),
                new UpdateProfessorRequest("M-1", "Ana", "ana@ucsal.br", "71999990000")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Docente não encontrado.");
    }

    // ---------------------------------------------------------------- deactivate (RF017, RF018, RN009)

    @Test
    void deactivateRecordsTheHistoryWithoutTouchingTheAccount() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");

        ProfessorResponse response = service.deactivate(ADMIN, ana.getId(), "Afastamento");

        assertThat(response.status()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(response.statusHistory()).singleElement().satisfies(entry -> {
            assertThat(entry.status()).isEqualTo(RegistrationStatus.INACTIVE);
            assertThat(entry.reason()).isEqualTo("Afastamento");
            assertThat(entry.changedAt()).isEqualTo(NOW);
            assertThat(entry.changedByAccountId()).isEqualTo(ADMIN);
        });
        // The account is blocked by the saga ORQ-04 in the identity-service (D53).
        verify(accounts, never()).deactivateAccount(any());
    }

    @Test
    void deactivatePublishesTheReason() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");

        service.deactivate(ADMIN, ana.getId(), "Desligamento");

        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.userId()).isEqualTo(ADMIN);
        assertThat(event.operationType()).isEqualTo(OperationType.DEACTIVATE);
        assertThat(event.oldValues()).containsEntry("status", "ACTIVE");
        assertThat(event.newValues()).containsEntry("status", "INACTIVE").containsEntry("reason", "Desligamento");
    }

    @Test
    void deactivateWithoutReasonChangesNothing() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");

        assertThatThrownBy(() -> service.deactivate(ADMIN, ana.getId(), " "))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("field").isEqualTo("reason");
        assertThat(ana.isActive()).isTrue();
        verify(events, never()).publishEvent(any());
    }

    @Test
    void deactivateAnInactiveProfessorIsRefused() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        ana.deactivate("Desligamento", ADMIN, NOW.minusSeconds(3600));

        assertThatThrownBy(() -> service.deactivate(ADMIN, ana.getId(), "Outro motivo"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O docente já está inativo.");
    }

    // ---------------------------------------------------------------- reactivate (ORQ-04)

    @Test
    void reactivateAddsAnActiveEntryToTheHistoryAndLogsIt() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        ana.deactivate("Afastamento", ADMIN, NOW.minusSeconds(60));

        ProfessorResponse response = service.reactivate(ADMIN, ana.getId());

        assertThat(response.status()).isEqualTo(RegistrationStatus.ACTIVE);
        // D55: the history only grows; the newest entry first.
        assertThat(response.statusHistory()).extracting(entry -> entry.status())
                .containsExactly(RegistrationStatus.ACTIVE, RegistrationStatus.INACTIVE);
        assertThat(response.statusHistory().getFirst().reason()).isEqualTo(ProfessorService.DEACTIVATION_UNDONE);
        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.operationType()).isEqualTo(OperationType.UPDATE);
        assertThat(event.oldValues()).containsEntry("status", "INACTIVE");
        assertThat(event.newValues()).containsEntry("status", "ACTIVE")
                .containsEntry("reason", ProfessorService.DEACTIVATION_UNDONE);
    }

    @Test
    void reactivateAnActiveProfessorIsRefused() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");

        assertThatThrownBy(() -> service.reactivate(ADMIN, ana.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O docente já está ativo.");
        verify(events, never()).publishEvent(any());
    }

    // ---------------------------------------------------------------- queries

    @Test
    void searchAnswersThePageWithItsCountsAndOrdersByNameThenId() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        when(professors.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(ana), PageRequest.of(0, 20), 1));

        PageResponse<ProfessorResponse> page = service.search("an", null, ccet.getId(), RegistrationStatus.ACTIVE, 0, 20);

        assertThat(page.content()).extracting(ProfessorResponse::fullName).containsExactly("Ana");
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.totalPages()).isEqualTo(1);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(professors).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getSort().stream().map(order -> order.getProperty()).toList())
                .containsExactly("fullName", "id");
    }

    @Test
    void searchBringsTheAccountOfEveryProfessorInOneCall() {
        // EST-11: the screen needs the account id for the profile and password-link routes.
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        Professor bruno = existingProfessor("M-2", "Bruno", "bruno@ucsal.br");
        UUID anaAccount = UUID.randomUUID();
        UUID brunoAccount = UUID.randomUUID();
        when(professors.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(ana, bruno), PageRequest.of(0, 20), 2));
        when(accounts.findAccountIds(Set.of(ana.getId(), bruno.getId())))
                .thenReturn(Map.of(ana.getId(), anaAccount, bruno.getId(), brunoAccount));

        PageResponse<ProfessorResponse> page = service.search(null, null, null, null, 0, 20);

        assertThat(page.content()).extracting(ProfessorResponse::accountId).containsExactly(anaAccount, brunoAccount);
        verify(accounts, times(1)).findAccountIds(any());
    }

    @Test
    void getBringsTheAccountOfTheProfessor() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        when(accounts.findAccountIds(Set.of(ana.getId()))).thenReturn(Map.of(ana.getId(), ACCOUNT));

        assertThat(service.get(ana.getId()).accountId()).isEqualTo(ACCOUNT);
    }

    @Test
    void updateAndDeactivateAnswerWithTheAccount() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        when(accounts.findAccountIds(Set.of(ana.getId()))).thenReturn(Map.of(ana.getId(), ACCOUNT));

        assertThat(service.update(ADMIN, ana.getId(), new UpdateProfessorRequest("M-1", "Ana Souza", "ana@ucsal.br",
                "71999990000")).professor().accountId()).isEqualTo(ACCOUNT);
        assertThat(service.deactivate(ADMIN, ana.getId(), "Afastamento").accountId()).isEqualTo(ACCOUNT);
    }

    @Test
    void getShowsTheHistoryMostRecentFirst() {
        Professor ana = existingProfessor("M-1", "Ana", "ana@ucsal.br");
        ana.deactivate("Afastamento", ADMIN, NOW);

        assertThat(service.get(ana.getId()).statusHistory())
                .extracting(ProfessorStatusResponse::reason)
                .containsExactly("Afastamento");
    }

    // ---------------------------------------------------------------- helpers

    private static CreateProfessorRequest createRequest(UUID centerId, String registrationNumber, String email) {
        return new CreateProfessorRequest(centerId, registrationNumber, "Ana Souza", email, "71999990000");
    }

    private AcademicCenter existingCenter(String name) {
        AcademicCenter center = withId(new AcademicCenter(ucsal, name, "ca@ucsal.br", "7132038100",
                TODAY.minusMonths(6)));
        when(centers.findById(center.getId())).thenReturn(Optional.of(center));
        return center;
    }

    private Professor existingProfessor(String registrationNumber, String name, String email) {
        Professor professor = withId(new Professor(registrationNumber, name, email, "71999990000", ccet,
                TODAY.minusYears(1)));
        when(professors.findById(professor.getId())).thenReturn(Optional.of(professor));
        return professor;
    }

    /** Simulates the id that JPA would generate. */
    private static <T> T withId(T entity) {
        if (ReflectionTestUtils.getField(entity, "id") == null) {
            ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        }
        return entity;
    }

    private List<AuditEvent> capturedEvents() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(events, atLeastOnce()).publishEvent(captor.capture());
        return captor.getAllValues().stream()
                .filter(AuditEvent.class::isInstance)
                .map(AuditEvent.class::cast)
                .toList();
    }
}
