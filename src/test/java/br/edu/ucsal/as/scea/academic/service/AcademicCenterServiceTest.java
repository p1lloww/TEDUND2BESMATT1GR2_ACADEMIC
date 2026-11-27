package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.shared.web.PageResponse;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.PageImpl;
import br.edu.ucsal.as.scea.academic.api.CenterSpacesQuery;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.CenterCoordinator;
import br.edu.ucsal.as.scea.academic.persistence.CourseRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionRepository;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicCenterResponse;
import br.edu.ucsal.as.scea.academic.service.dto.AssignCoordinatorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateAcademicCenterRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateAcademicCenterRequest;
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
 * Use cases of the Academic Center (EST-02) with the repositories replaced by mocks: no database.
 * The rules kept by the entity itself are tested in {@code AcademicCenterTest}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AcademicCenterServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Bahia");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 9);
    private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-000000000009");

    @Mock
    private AcademicCenterRepository centers;
    @Mock
    private InstitutionRepository institutions;
    @Mock
    private ProfessorRepository professors;
    @Mock
    private CourseRepository courses;
    @Mock
    private ApplicationEventPublisher events;
    @Mock
    private CenterSpacesQuery centerSpacesQuery;

    private AcademicCenterService service;
    private Institution ucsal;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(10, 0).atZone(ZONE).toInstant(), ZONE);
        service = new AcademicCenterService(centers, institutions, professors, courses, events, clock,
                centerSpacesQuery);
        when(centers.saveAndFlush(any())).thenAnswer(call -> withId(call.getArgument(0)));
        ucsal = existingInstitution("UCSal");
    }

    // ---------------------------------------------------------------- create

    @Test
    void createRegistersActiveCenterInTheInstitution() {
        AcademicCenterResponse response = service.create(ADMIN, createRequest(ucsal.getId(), "CCET"));

        assertThat(response.status()).isEqualTo(RegistrationStatus.ACTIVE);
        assertThat(response.registeredAt()).isEqualTo(TODAY);
        assertThat(response.institutionId()).isEqualTo(ucsal.getId());
        assertThat(response.institutionAcronym()).isEqualTo("UCSal");
        assertThat(response.currentCoordinator()).isNull();

        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.userId()).isEqualTo(ADMIN);
        assertThat(event.operationType()).isEqualTo(OperationType.CREATE);
        assertThat(event.entityType()).isEqualTo("AcademicCenter");
        assertThat(event.newValues()).containsEntry("name", "CCET").containsEntry("status", "ACTIVE");
    }

    @Test
    void inactiveInstitutionDoesNotReceiveNewCenter() {
        ucsal.deactivate();

        assertThatThrownBy(() -> service.create(ADMIN, createRequest(ucsal.getId(), "CCET")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("A IES está inativa e não pode receber novos vínculos.");
        verify(centers, never()).saveAndFlush(any());
    }

    @Test
    void unknownInstitutionReturnsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(institutions.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(ADMIN, createRequest(unknown, "CCET")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("IES não encontrada.");
    }

    @Test
    void nameIsUniqueInTheInstitution() {
        when(centers.existsByInstitutionIdAndNameIgnoreCase(ucsal.getId(), "ccet")).thenReturn(true);

        assertThatThrownBy(() -> service.create(ADMIN, createRequest(ucsal.getId(), "ccet")))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Já existe um CA com este nome nesta IES.");
    }

    // ---------------------------------------------------------------- update and deactivate

    @Test
    void updateIsAllowedEvenIfTheInstitutionWasDeactivated() {
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        ucsal.deactivate();

        AcademicCenterResponse response = service.update(ADMIN, ccet.getId(), updateRequest("CCET Novo"));

        assertThat(response.name()).isEqualTo("CCET Novo");
        assertThat(response.institutionId()).isEqualTo(ucsal.getId());
        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.oldValues()).containsEntry("name", "CCET");
        assertThat(event.newValues()).containsEntry("name", "CCET Novo");
    }

    @Test
    void updateChecksTheNameAmongTheOtherCentersOfTheInstitution() {
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        when(centers.existsByInstitutionIdAndNameIgnoreCaseAndIdNot(ucsal.getId(), "CEDU", ccet.getId()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.update(ADMIN, ccet.getId(), updateRequest("CEDU")))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Já existe um CA com este nome nesta IES.");
        assertThat(ccet.getName()).isEqualTo("CCET");
    }

    @Test
    void deactivatePublishesDeactivate() {
        AcademicCenter ccet = existingCenter(ucsal, "CCET");

        AcademicCenterResponse response = service.deactivate(ADMIN, ccet.getId());

        assertThat(response.status()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(capturedEvents().getFirst().operationType()).isEqualTo(OperationType.DEACTIVATE);
    }

    @Test
    void deactivateIsRefusedWhileTheCenterHasActiveProfessors() {
        // D28: no cascade; each professor is deactivated first, with its reason (RN009).
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        when(professors.countByCenterIdAndStatus(ccet.getId(), RegistrationStatus.ACTIVE)).thenReturn(3L);

        assertThatThrownBy(() -> service.deactivate(ADMIN, ccet.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O CA tem docentes ativos (3). Inative-os antes de inativar o CA.");
        assertThat(ccet.isActive()).isTrue();
        verify(events, never()).publishEvent(any());
    }

    @Test
    void deactivateIsRefusedWhileTheCenterHasActiveCourses() {
        // D28 (EST-03): no cascade; each course is deactivated first.
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        when(courses.countByCenterIdAndStatus(ccet.getId(), RegistrationStatus.ACTIVE)).thenReturn(2L);

        assertThatThrownBy(() -> service.deactivate(ADMIN, ccet.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O CA tem cursos ativos (2). Inative-os antes de inativar o CA.");
        assertThat(ccet.isActive()).isTrue();
        verify(events, never()).publishEvent(any());
    }

    @Test
    void deactivateIsRefusedWhileTheCenterHasActiveSpaces() {
        // D28: the spaces are deactivated first by the collaborator (RF029).
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        when(centerSpacesQuery.hasActiveSpaces(ccet.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.deactivate(ADMIN, ccet.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O CA tem espaços acadêmicos ativos. Inative-os antes de inativar o CA.");
        assertThat(ccet.isActive()).isTrue();
        verify(events, never()).publishEvent(any());
    }

    @Test
    void unknownCenterReturnsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(centers.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(unknown))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("CA não encontrado.");
    }

    // ---------------------------------------------------------------- search

    @Test
    void searchAnswersThePageWithItsCountsAndOrdersByNameThenId() {
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        when(centers.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(ccet), PageRequest.of(1, 10), 11));

        PageResponse<AcademicCenterResponse> page = service.search("cc", ucsal.getId(), RegistrationStatus.ACTIVE, 1, 10);

        assertThat(page.content()).extracting(AcademicCenterResponse::name).containsExactly("CCET");
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(10);
        assertThat(page.totalElements()).isEqualTo(11);
        assertThat(page.totalPages()).isEqualTo(2);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(centers).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getSort().stream().map(order -> order.getProperty()).toList())
                .containsExactly("name", "id");
    }

    // ---------------------------------------------------------------- coordinator (RN004, D19)

    @Test
    void assignCoordinatorFlushesTheEndOfTheCurrentOneBeforeTheNewOne() {
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        CenterCoordinator previous = withId(ccet.assignCoordinator(existingProfessor(ccet, "Ana"), TODAY.minusMonths(3)));
        Professor bruno = existingProfessor(ccet, "Bruno");
        // Records, on each flush, how many coordinators are current: the database allows at most one.
        List<Long> currentOnFlush = new ArrayList<>();
        doAnswer(call -> currentOnFlush.add(
                ccet.getCoordinators().stream().filter(CenterCoordinator::isCurrent).count()))
                .when(centers).flush();

        AcademicCenterResponse response = service.assignCoordinator(ADMIN, ccet.getId(),
                new AssignCoordinatorRequest(bruno.getId()));

        assertThat(currentOnFlush).isNotEmpty().allMatch(count -> count <= 1);
        assertThat(currentOnFlush.getFirst()).isZero();
        assertThat(previous.getEndedAt()).isEqualTo(TODAY);
        assertThat(response.currentCoordinator().professorName()).isEqualTo("Bruno");
        assertThat(response.coordinatorHistory()).hasSize(2);
        assertThat(capturedEvents()).extracting(AuditEvent::operationType)
                .containsExactly(OperationType.UPDATE, OperationType.CREATE);
    }

    @Test
    void firstCoordinatorIsAssignedWithoutEndingAnyone() {
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        Professor ana = existingProfessor(ccet, "Ana");

        AcademicCenterResponse response = service.assignCoordinator(ADMIN, ccet.getId(), new AssignCoordinatorRequest(ana.getId()));

        assertThat(response.currentCoordinator().professorId()).isEqualTo(ana.getId());
        assertThat(capturedEvents()).extracting(AuditEvent::operationType).containsExactly(OperationType.CREATE);
    }

    @Test
    void unknownProfessorReturnsNotFound() {
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        UUID unknown = UUID.randomUUID();
        when(professors.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assignCoordinator(ADMIN, ccet.getId(), new AssignCoordinatorRequest(unknown)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Docente não encontrado.");
    }

    @Test
    void professorOfAnotherCenterIsRefusedAndNothingIsFlushed() {
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        AcademicCenter cedu = existingCenter(ucsal, "CEDU");
        Professor carla = existingProfessor(cedu, "Carla");

        assertThatThrownBy(() -> service.assignCoordinator(ADMIN, ccet.getId(), new AssignCoordinatorRequest(carla.getId())))
                .isInstanceOf(BusinessRuleException.class);
        verify(centers, never()).flush();
    }

    @Test
    void everyAuditEventCarriesTheAdministratorOfTheRequest() {
        // RF021, EST-12: no change of the CA or of its coordinator is logged without its author.
        service.create(ADMIN, createRequest(ucsal.getId(), "CEDU"));
        AcademicCenter ccet = existingCenter(ucsal, "CCET");
        Professor ana = existingProfessor(ccet, "Ana");
        Professor bruno = existingProfessor(ccet, "Bruno");

        service.update(ADMIN, ccet.getId(), updateRequest("CCET Novo"));
        service.assignCoordinator(ADMIN, ccet.getId(), new AssignCoordinatorRequest(ana.getId()));
        service.assignCoordinator(ADMIN, ccet.getId(), new AssignCoordinatorRequest(bruno.getId()));
        service.deactivate(ADMIN, ccet.getId());

        assertThat(capturedEvents()).hasSize(6)
                .allSatisfy(event -> assertThat(event.userId()).isEqualTo(ADMIN));
    }

    // ---------------------------------------------------------------- helpers

    private static CreateAcademicCenterRequest createRequest(UUID institutionId, String name) {
        return new CreateAcademicCenterRequest(institutionId, name, "ccet@ucsal.br", "7132038100");
    }

    private static UpdateAcademicCenterRequest updateRequest(String name) {
        return new UpdateAcademicCenterRequest(name, "ccet@ucsal.br", "7132038100");
    }

    private Institution existingInstitution(String acronym) {
        Institution institution = withId(new Institution(acronym, "Universidade " + acronym,
                "contato@" + acronym.toLowerCase() + ".br", "7132038000", TODAY.minusYears(1)));
        when(institutions.findById(institution.getId())).thenReturn(Optional.of(institution));
        return institution;
    }

    private AcademicCenter existingCenter(Institution institution, String name) {
        AcademicCenter center = withId(new AcademicCenter(institution, name, "ca@ucsal.br", "7132038100",
                TODAY.minusMonths(6)));
        when(centers.findById(center.getId())).thenReturn(Optional.of(center));
        return center;
    }

    private Professor existingProfessor(AcademicCenter center, String name) {
        Professor professor = withId(new Professor("M-" + name, name, name.toLowerCase() + "@ucsal.br",
                "71999990000", center, TODAY.minusYears(1)));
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
