package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Course;
import br.edu.ucsal.as.scea.academic.persistence.CourseCoordinator;
import br.edu.ucsal.as.scea.academic.persistence.CourseRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.persistence.Shift;
import br.edu.ucsal.as.scea.academic.persistence.ShiftRepository;
import br.edu.ucsal.as.scea.academic.service.dto.AssignCoordinatorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CourseResponse;
import br.edu.ucsal.as.scea.academic.service.dto.CreateCourseRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ShiftResponse;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateCourseRequest;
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
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Use cases of the course (EST-03) with the repositories replaced by mocks: no database.
 * The rules kept by the entity itself are tested in {@code CourseTest}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CourseServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Bahia");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 9);
    private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-000000000009");

    @Mock
    private CourseRepository courses;
    @Mock
    private AcademicCenterRepository centers;
    @Mock
    private ShiftRepository shifts;
    @Mock
    private ProfessorRepository professors;
    @Mock
    private ApplicationEventPublisher events;

    private CourseService service;
    private AcademicCenter ccet;
    private final Map<UUID, Shift> shiftTable = new java.util.HashMap<>();
    private Shift morning;
    private Shift evening;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(10, 0).atZone(ZONE).toInstant(), ZONE);
        service = new CourseService(courses, centers, shifts, professors, events, clock);
        when(courses.saveAndFlush(any())).thenAnswer(call -> withId(call.getArgument(0)));
        // findAllById returns only the shifts that exist, like the database.
        when(shifts.findAllById(any())).thenAnswer(call -> {
            Collection<UUID> ids = call.getArgument(0);
            return ids.stream().map(shiftTable::get).filter(java.util.Objects::nonNull).toList();
        });

        Institution ucsal = withId(new Institution("UCSal", "Universidade Católica do Salvador",
                "contato@ucsal.br", "7132038000", TODAY.minusYears(1)));
        ccet = existingCenter(ucsal, "CCET");
        morning = existingShift("Matutino");
        evening = existingShift("Noturno");
    }

    // ---------------------------------------------------------------- create

    @Test
    void createRegistersActiveCourseInTheCenterWithItsShifts() {
        CourseResponse response = service.create(ADMIN, createRequest(ccet.getId(), "ESW", morning, evening));

        assertThat(response.status()).isEqualTo(RegistrationStatus.ACTIVE);
        assertThat(response.registeredAt()).isEqualTo(TODAY);
        assertThat(response.centerId()).isEqualTo(ccet.getId());
        assertThat(response.centerName()).isEqualTo("CCET");
        assertThat(response.shifts()).extracting(ShiftResponse::name).containsExactly("Matutino", "Noturno");

        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.userId()).isEqualTo(ADMIN);
        assertThat(event.operationType()).isEqualTo(OperationType.CREATE);
        assertThat(event.entityType()).isEqualTo("Course");
        assertThat(event.newValues()).containsEntry("acronym", "ESW").containsEntry("shifts", "Matutino, Noturno");
    }

    @Test
    void inactiveCenterDoesNotReceiveNewCourse() {
        ccet.deactivate();

        assertThatThrownBy(() -> service.create(ADMIN, createRequest(ccet.getId(), "ESW", morning)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O CA está inativo e não pode receber novos vínculos.");
        verify(courses, never()).saveAndFlush(any());
    }

    @Test
    void unknownCenterReturnsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(centers.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(ADMIN, createRequest(unknown, "ESW", morning)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("CA não encontrado.");
    }

    @Test
    void unknownShiftReturnsNotFound() {
        CreateCourseRequest request = new CreateCourseRequest(ccet.getId(), "ESW", "Engenharia de Software",
                Set.of(morning.getId(), UUID.randomUUID()));

        assertThatThrownBy(() -> service.create(ADMIN, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Turno não encontrado.");
    }

    @Test
    void acronymIsUniqueInTheCenter() {
        when(courses.existsByCenterIdAndAcronymIgnoreCase(ccet.getId(), "esw")).thenReturn(true);

        assertThatThrownBy(() -> service.create(ADMIN, createRequest(ccet.getId(), "esw", morning)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Já existe um curso com esta sigla neste CA.");
    }

    // ---------------------------------------------------------------- update and deactivate

    @Test
    void updateChangesShiftsAndPublishesOldAndNewValues() {
        Course course = existingCourse("ESW", morning);

        CourseResponse response = service.update(ADMIN, course.getId(), new UpdateCourseRequest("ESW",
                "Engenharia de Software", Set.of(evening.getId())));

        assertThat(response.shifts()).extracting(ShiftResponse::name).containsExactly("Noturno");
        AuditEvent event = capturedEvents().getFirst();
        assertThat(event.operationType()).isEqualTo(OperationType.UPDATE);
        assertThat(event.oldValues()).containsEntry("shifts", "Matutino");
        assertThat(event.newValues()).containsEntry("shifts", "Noturno");
    }

    @Test
    void deactivatePublishesDeactivate() {
        Course course = existingCourse("ESW", morning);

        CourseResponse response = service.deactivate(ADMIN, course.getId());

        assertThat(response.status()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(capturedEvents().getFirst().operationType()).isEqualTo(OperationType.DEACTIVATE);
    }

    @Test
    void unknownCourseReturnsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(courses.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(unknown))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Curso não encontrado.");
    }

    // ---------------------------------------------------------------- coordinator (D19)

    @Test
    void assignCoordinatorFlushesTheEndOfTheCurrentOneBeforeTheNewOne() {
        Course course = existingCourse("ESW", morning);
        CourseCoordinator previous = withId(course.assignCoordinator(existingProfessor(ccet, "Ana"), TODAY.minusMonths(2)));
        Professor bruno = existingProfessor(ccet, "Bruno");
        // Records, on each flush, how many coordinators are current: the database allows at most one.
        List<Long> currentOnFlush = new ArrayList<>();
        doAnswer(call -> currentOnFlush.add(
                course.getCoordinators().stream().filter(CourseCoordinator::isCurrent).count()))
                .when(courses).flush();

        CourseResponse response = service.assignCoordinator(ADMIN, course.getId(), new AssignCoordinatorRequest(bruno.getId()));

        assertThat(currentOnFlush).isNotEmpty().allMatch(count -> count <= 1);
        assertThat(currentOnFlush.getFirst()).isZero();
        assertThat(previous.getEndedAt()).isEqualTo(TODAY);
        assertThat(response.currentCoordinator().professorName()).isEqualTo("Bruno");
        assertThat(response.coordinatorHistory()).hasSize(2);
        assertThat(capturedEvents()).extracting(AuditEvent::operationType)
                .containsExactly(OperationType.UPDATE, OperationType.CREATE);
    }

    @Test
    void professorOfAnotherCenterIsRefusedAndNothingIsFlushed() {
        Course course = existingCourse("ESW", morning);
        AcademicCenter cedu = existingCenter(ccet.getInstitution(), "CEDU");
        Professor carla = existingProfessor(cedu, "Carla");

        assertThatThrownBy(() -> service.assignCoordinator(ADMIN, course.getId(), new AssignCoordinatorRequest(carla.getId())))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O coordenador deve ser um docente do CA do curso.");
        verify(courses, never()).flush();
    }

    @Test
    void unknownProfessorReturnsNotFound() {
        Course course = existingCourse("ESW", morning);
        UUID unknown = UUID.randomUUID();
        when(professors.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assignCoordinator(ADMIN, course.getId(), new AssignCoordinatorRequest(unknown)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Docente não encontrado.");
    }

    @Test
    void everyAuditEventCarriesTheAdministratorOfTheRequest() {
        // RF021, EST-12: no change of the course or of its coordinator is logged without its author.
        service.create(ADMIN, createRequest(ccet.getId(), "ESW", morning, evening));
        Course course = existingCourse("DIR", morning);
        Professor ana = existingProfessor(ccet, "Ana");
        Professor bruno = existingProfessor(ccet, "Bruno");

        service.update(ADMIN, course.getId(), new UpdateCourseRequest("DIR", "Direito", Set.of(evening.getId())));
        service.assignCoordinator(ADMIN, course.getId(), new AssignCoordinatorRequest(ana.getId()));
        service.assignCoordinator(ADMIN, course.getId(), new AssignCoordinatorRequest(bruno.getId()));
        service.deactivate(ADMIN, course.getId());

        assertThat(capturedEvents()).hasSize(6)
                .allSatisfy(event -> assertThat(event.userId()).isEqualTo(ADMIN));
    }

    // ---------------------------------------------------------------- helpers

    private static CreateCourseRequest createRequest(UUID centerId, String acronym, Shift... offered) {
        Set<UUID> ids = java.util.Arrays.stream(offered).map(Shift::getId).collect(Collectors.toSet());
        return new CreateCourseRequest(centerId, acronym, "Engenharia de Software", ids);
    }

    private AcademicCenter existingCenter(Institution institution, String name) {
        AcademicCenter center = withId(new AcademicCenter(institution, name, "ca@ucsal.br", "7132038100",
                TODAY.minusMonths(6)));
        when(centers.findById(center.getId())).thenReturn(Optional.of(center));
        return center;
    }

    private Shift existingShift(String name) {
        Shift shift = withId(new Shift(name));
        shiftTable.put(shift.getId(), shift);
        return shift;
    }

    private Course existingCourse(String acronym, Shift... offered) {
        Course course = withId(new Course(ccet, acronym, "Engenharia de Software", List.of(offered),
                TODAY.minusMonths(3)));
        when(courses.findById(course.getId())).thenReturn(Optional.of(course));
        return course;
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
