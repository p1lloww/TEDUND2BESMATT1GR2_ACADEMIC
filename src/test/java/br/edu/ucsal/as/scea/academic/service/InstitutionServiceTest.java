package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionRepository;
import br.edu.ucsal.as.scea.academic.persistence.ProRectorate;
import br.edu.ucsal.as.scea.academic.persistence.Rector;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.dto.AppointProRectorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.AppointRectorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateInstitutionRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProRectorateRequest;
import br.edu.ucsal.as.scea.academic.service.dto.InstitutionDetailsResponse;
import br.edu.ucsal.as.scea.academic.service.dto.RenameProRectorateRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateInstitutionRequest;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Use cases of the IES (EST-01) with the repository replaced by a mock: no database needed.
 * The rules kept by the entity itself are tested in {@code InstitutionTest}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InstitutionServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Bahia");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 8);
    private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-000000000009");

    @Mock
    private InstitutionRepository institutions;
    @Mock
    private AcademicCenterRepository centers;
    @Mock
    private ApplicationEventPublisher events;

    private InstitutionService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(10, 0).atZone(ZONE).toInstant(), ZONE);
        service = new InstitutionService(institutions, centers, events, clock);
        when(institutions.saveAndFlush(any())).thenAnswer(call -> withId(call.getArgument(0)));
    }

    // ---------------------------------------------------------------- create

    @Test
    void createRegistersActiveInstitutionWithTodaysDateAndPublishesAudit() {
        InstitutionDetailsResponse response = service.create(ADMIN, createRequest("UCSal", null));

        assertThat(response.status()).isEqualTo(RegistrationStatus.ACTIVE);
        assertThat(response.registeredAt()).isEqualTo(TODAY);
        assertThat(response.currentRector()).isNull();

        List<AuditEvent> audit = capturedEvents();
        assertThat(audit).hasSize(1);
        assertThat(audit.getFirst().userId()).isEqualTo(ADMIN);
        assertThat(audit.getFirst().operationType()).isEqualTo(OperationType.CREATE);
        assertThat(audit.getFirst().entityType()).isEqualTo("Institution");
        assertThat(audit.getFirst().newValues()).containsEntry("acronym", "UCSal").containsEntry("status", "ACTIVE");
    }

    @Test
    void createWithRectorAppointsTheRectorToo() {
        InstitutionDetailsResponse response = service.create(ADMIN, createRequest("UCSal", "Maria Reitora"));

        assertThat(response.currentRector().name()).isEqualTo("Maria Reitora");
        assertThat(response.currentRector().startedAt()).isEqualTo(TODAY);
        assertThat(capturedEvents()).extracting(AuditEvent::entityType).containsExactly("Institution", "Rector");
    }

    @Test
    void createRefusesDuplicatedAcronym() {
        when(institutions.existsByAcronymIgnoreCase("UCSAL")).thenReturn(true);

        assertThatThrownBy(() -> service.create(ADMIN, createRequest("UCSAL", null)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Já existe uma IES com esta sigla.");
        verify(institutions, never()).saveAndFlush(any());
    }

    // ---------------------------------------------------------------- update, deactivate, get

    @Test
    void updateRefusesAcronymOfAnotherInstitution() {
        Institution institution = existingInstitution();
        when(institutions.existsByAcronymIgnoreCaseAndIdNot("UFBA", institution.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.update(ADMIN, institution.getId(),
                new UpdateInstitutionRequest("UFBA", "Outra", "a@b.com", "7133334444")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updatePublishesOldAndNewValues() {
        Institution institution = existingInstitution();

        service.update(ADMIN, institution.getId(), new UpdateInstitutionRequest("UCSal", "Novo Nome", "a@b.com", "7133334444"));

        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.operationType()).isEqualTo(OperationType.UPDATE);
        assertThat(event.oldValues()).containsEntry("name", "Universidade Católica do Salvador");
        assertThat(event.newValues()).containsEntry("name", "Novo Nome");
    }

    @Test
    void deactivatePublishesDeactivate() {
        Institution institution = existingInstitution();

        InstitutionDetailsResponse response = service.deactivate(ADMIN, institution.getId());

        assertThat(response.status()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(capturedEvents().getFirst().operationType()).isEqualTo(OperationType.DEACTIVATE);
    }

    @Test
    void deactivateIsRefusedWhileTheInstitutionHasActiveCenters() {
        // D28: no cascade; the active CAs are deactivated first.
        Institution institution = existingInstitution();
        when(centers.findByInstitutionIdAndStatusOrderByNameAsc(institution.getId(), RegistrationStatus.ACTIVE))
                .thenReturn(List.of(
                        new AcademicCenter(institution, "CCET", "ccet@ucsal.br", "7132038100", TODAY),
                        new AcademicCenter(institution, "CEDU", "cedu@ucsal.br", "7132038200", TODAY)));

        assertThatThrownBy(() -> service.deactivate(ADMIN, institution.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("A IES tem CAs ativos (CCET, CEDU). Inative-os antes de inativar a IES.");
        assertThat(institution.isActive()).isTrue();
        verify(events, never()).publishEvent(any());
    }

    @Test
    void unknownInstitutionReturnsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(institutions.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(unknown))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("IES não encontrada.");
    }

    // ---------------------------------------------------------------- rector (RN001)

    @Test
    void appointRectorFlushesTheEndOfTheCurrentRectorBeforeTheNewOne() {
        Institution institution = existingInstitution();
        Rector previous = withId(institution.appointRector("Reitor Antigo", TODAY.minusYears(2)));
        // Records, on each flush, how many rectors are current: the database allows at most one.
        List<Long> currentRectorsOnFlush = new ArrayList<>();
        doAnswer(call -> currentRectorsOnFlush.add(
                institution.getRectors().stream().filter(Rector::isCurrent).count()))
                .when(institutions).flush();

        InstitutionDetailsResponse response = service.appointRector(ADMIN, institution.getId(),
                new AppointRectorRequest("Reitora Nova"));

        assertThat(currentRectorsOnFlush).isNotEmpty().allMatch(count -> count <= 1);
        assertThat(currentRectorsOnFlush.getFirst()).isZero();
        assertThat(previous.getEndedAt()).isEqualTo(TODAY);
        assertThat(response.currentRector().name()).isEqualTo("Reitora Nova");
        assertThat(response.rectorHistory()).hasSize(2);
        assertThat(capturedEvents()).extracting(AuditEvent::operationType)
                .containsExactly(OperationType.UPDATE, OperationType.CREATE);
    }

    @Test
    void appointRectorOnInactiveInstitutionChangesNothing() {
        Institution institution = existingInstitution();
        institution.deactivate();

        assertThatThrownBy(() -> service.appointRector(ADMIN, institution.getId(), new AppointRectorRequest("Maria")))
                .isInstanceOf(BusinessRuleException.class);
        verify(institutions, never()).flush();
        assertThat(institution.getRectors()).isEmpty();
    }

    // ---------------------------------------------------------------- author of the log (RF021, EST-12)

    @Test
    void everyAuditEventCarriesTheAdministratorOfTheRequest() {
        // No change of the IES, rector or pro-rectorate is logged without its author.
        service.create(ADMIN, createRequest("UCB", "Maria Reitora"));
        Institution institution = existingInstitution();
        ProRectorate proRectorate = withId(institution.addProRectorate("Graduação", "João", TODAY.minusYears(1)));

        service.update(ADMIN, institution.getId(),
                new UpdateInstitutionRequest("UCSal", "Novo Nome", "a@b.com", "7133334444"));
        service.appointRector(ADMIN, institution.getId(), new AppointRectorRequest("Reitora Nova"));
        service.addProRectorate(ADMIN, institution.getId(), new CreateProRectorateRequest("Pesquisa", "Ana"));
        service.renameProRectorate(ADMIN, institution.getId(), proRectorate.getId(),
                new RenameProRectorateRequest("Ensino de Graduação"));
        service.appointProRector(ADMIN, institution.getId(), proRectorate.getId(), new AppointProRectorRequest("Carlos"));
        service.deactivateProRectorate(ADMIN, institution.getId(), proRectorate.getId());
        service.deactivate(ADMIN, institution.getId());

        assertThat(capturedEvents()).hasSize(11)
                .allSatisfy(event -> assertThat(event.userId()).isEqualTo(ADMIN));
    }

    // ---------------------------------------------------------------- pro-rectorates (RN002)

    @Test
    void addProRectoratePublishesProRectorateAndAppointment() {
        Institution institution = existingInstitution();

        InstitutionDetailsResponse response = service.addProRectorate(ADMIN, institution.getId(),
                new CreateProRectorateRequest("Graduação", "João"));

        assertThat(response.proRectorates()).singleElement().satisfies(proRectorate -> {
            assertThat(proRectorate.name()).isEqualTo("Graduação");
            assertThat(proRectorate.currentProRector().name()).isEqualTo("João");
        });
        assertThat(capturedEvents()).extracting(AuditEvent::entityType)
                .containsExactly("ProRectorate", "ProRectorateAppointment");
    }

    @Test
    void appointProRectorOnInactiveInstitutionIsRefused() {
        Institution institution = existingInstitution();
        ProRectorate proRectorate = withId(institution.addProRectorate("Graduação", "João", TODAY.minusYears(1)));
        institution.deactivate();

        assertThatThrownBy(() -> service.appointProRector(ADMIN, institution.getId(), proRectorate.getId(),
                new AppointProRectorRequest("Ana")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("A IES está inativa e não pode receber novos vínculos.");
    }

    @Test
    void appointProRectorEndsTheCurrentAppointment() {
        Institution institution = existingInstitution();
        ProRectorate proRectorate = withId(institution.addProRectorate("Graduação", "João", TODAY.minusYears(1)));

        InstitutionDetailsResponse response = service.appointProRector(ADMIN, institution.getId(), proRectorate.getId(),
                new AppointProRectorRequest("Ana"));

        assertThat(response.proRectorates().getFirst().currentProRector().name()).isEqualTo("Ana");
        assertThat(response.proRectorates().getFirst().proRectorHistory()).hasSize(2);
        verify(institutions, atLeastOnce()).flush();
    }

    @Test
    void renameProRectoratePublishesOldAndNewName() {
        Institution institution = existingInstitution();
        ProRectorate proRectorate = withId(institution.addProRectorate("Graduação", "João", TODAY.minusYears(1)));

        InstitutionDetailsResponse response = service.renameProRectorate(ADMIN, institution.getId(), proRectorate.getId(),
                new RenameProRectorateRequest("Ensino de Graduação"));

        assertThat(response.proRectorates().getFirst().name()).isEqualTo("Ensino de Graduação");
        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.operationType()).isEqualTo(OperationType.UPDATE);
        assertThat(event.entityId()).isEqualTo(proRectorate.getId());
        assertThat(event.oldValues()).containsEntry("name", "Graduação");
        assertThat(event.newValues()).containsEntry("name", "Ensino de Graduação");
    }

    @Test
    void deactivateProRectorateKeepsTheHistoryAndPublishesDeactivate() {
        Institution institution = existingInstitution();
        ProRectorate proRectorate = withId(institution.addProRectorate("Graduação", "João", TODAY.minusYears(1)));

        InstitutionDetailsResponse response = service.deactivateProRectorate(ADMIN, institution.getId(), proRectorate.getId());

        assertThat(response.proRectorates().getFirst().status()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(response.proRectorates().getFirst().proRectorHistory()).hasSize(1);
        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.operationType()).isEqualTo(OperationType.DEACTIVATE);
        assertThat(event.oldValues()).containsEntry("status", "ACTIVE");
        assertThat(event.newValues()).containsEntry("status", "INACTIVE");
    }

    @Test
    void unknownProRectorateReturnsNotFound() {
        Institution institution = existingInstitution();

        assertThatThrownBy(() -> service.deactivateProRectorate(ADMIN, institution.getId(), UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(events, never()).publishEvent(any());
    }

    // ---------------------------------------------------------------- helpers

    private static CreateInstitutionRequest createRequest(String acronym, String rectorName) {
        return new CreateInstitutionRequest(acronym, "Universidade Católica do Salvador", "contato@ucsal.br",
                "7132038000", rectorName);
    }

    private Institution existingInstitution() {
        Institution institution = withId(new Institution("UCSal", "Universidade Católica do Salvador",
                "contato@ucsal.br", "7132038000", TODAY.minusYears(1)));
        when(institutions.findById(institution.getId())).thenReturn(Optional.of(institution));
        return institution;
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
