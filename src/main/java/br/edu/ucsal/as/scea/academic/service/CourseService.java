package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.shared.web.PageResponse;
import br.edu.ucsal.as.scea.shared.persistence.Paging;
import br.edu.ucsal.as.scea.academic.persistence.CourseSpecifications;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Course;
import br.edu.ucsal.as.scea.academic.persistence.CourseCoordinator;
import br.edu.ucsal.as.scea.academic.persistence.CourseRepository;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.persistence.Shift;
import br.edu.ucsal.as.scea.academic.persistence.ShiftRepository;
import br.edu.ucsal.as.scea.academic.service.dto.AssignCoordinatorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CoordinatorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.CourseResponse;
import br.edu.ucsal.as.scea.academic.service.dto.CreateCourseRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ShiftResponse;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateCourseRequest;
import br.edu.ucsal.as.scea.shared.audit.AuditEvent;
import br.edu.ucsal.as.scea.shared.audit.OperationType;
import br.edu.ucsal.as.scea.shared.exception.ConflictException;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Use cases of the course and its coordinator (EST-03, DOC-01).
 *
 * <p>Requirements: RF012 to RF014, RN005, RN007, RN008. Decisions: D04, D07, D19, D24.
 * The rules that depend only on the course are in {@link Course} (D24); here stay the ones that
 * need other records (active CA, unique acronym in the CA, the shifts and the professor), the
 * transaction and the {@link AuditEvent} of every change (RF021).
 */
@Service
public class CourseService {

    private static final String COURSE = "Course";
    private static final String COURSE_COORDINATOR = "CourseCoordinator";

    private final CourseRepository courses;
    private final AcademicCenterRepository centers;
    private final ShiftRepository shifts;
    private final ProfessorRepository professors;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public CourseService(CourseRepository courses, AcademicCenterRepository centers, ShiftRepository shifts,
                         ProfessorRepository professors, ApplicationEventPublisher events, Clock clock) {
        this.courses = courses;
        this.centers = centers;
        this.shifts = shifts;
        this.professors = professors;
        this.events = events;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- queries

    /** Lists the courses ordered by acronym, optionally filtered by CA and status. */
    @Transactional(readOnly = true)
    public PageResponse<CourseResponse> search(String acronym, String description, UUID centerId,
                                               RegistrationStatus status, int page, int size) {
        return PageResponse.of(
                courses.findAll(CourseSpecifications.filter(acronym, description, centerId, status),
                        Paging.of(page, size, "acronym")),
                CourseService::response);
    }

    @Transactional(readOnly = true)
    public CourseResponse get(UUID courseId) {
        return response(findCourse(courseId));
    }

    // ---------------------------------------------------------------- course

    /** Registers an active course with today's date in an active CA (RF012, RN005, RN008). */
    @Transactional
    public CourseResponse create(UUID administratorId, CreateCourseRequest request) {
        AcademicCenter center = centers.findById(request.centerId())
                .orElseThrow(() -> new ResourceNotFoundException("CA não encontrado."));
        center.requireActiveForNewLinks();
        checkAcronymIsFree(request.centerId(), request.acronym(), null);

        Course course = courses.saveAndFlush(new Course(
                center, request.acronym(), request.description(), findShifts(request.shiftIds()), today()));
        publish(administratorId, OperationType.CREATE, COURSE, course.getId(), Map.of(), values(course));
        return response(course);
    }

    /**
     * Changes the data and the shifts of the course (RF013). The CA is not editable: changing it
     * would move the coordinator to another CA (same reasoning as D27).
     */
    @Transactional
    public CourseResponse update(UUID administratorId, UUID courseId, UpdateCourseRequest request) {
        Course course = findCourse(courseId);
        checkAcronymIsFree(course.getCenter().getId(), request.acronym(), courseId);

        Map<String, String> before = values(course);
        course.update(request.acronym(), request.description(), findShifts(request.shiftIds()));
        publish(administratorId, OperationType.UPDATE, COURSE, courseId, before, values(course));
        return response(course);
    }

    /** Deactivates the course when it is no longer offered (RF014). Nothing is deleted (D07, RN007). */
    @Transactional
    public CourseResponse deactivate(UUID administratorId, UUID courseId) {
        Course course = findCourse(courseId);
        Map<String, String> before = values(course);
        course.deactivate();
        publish(administratorId, OperationType.DEACTIVATE, COURSE, courseId, before, values(course));
        return response(course);
    }

    // ---------------------------------------------------------------- coordinator

    /**
     * Appoints the coordinator of the course, an active professor of the course's CA (RF012, D19).
     * The current one, if any, is ended today and stays in the history.
     */
    @Transactional
    public CourseResponse assignCoordinator(UUID administratorId, UUID courseId, AssignCoordinatorRequest request) {
        Course course = findCourse(courseId);
        Professor professor = professors.findById(request.professorId())
                .orElseThrow(() -> new ResourceNotFoundException("Docente não encontrado."));
        course.checkCanAssignCoordinator(professor);

        Optional<CourseCoordinator> previous = course.currentCoordinator();
        Map<String, String> previousBefore = previous.map(old -> values(course, old)).orElse(null);
        // The database allows only one current coordinator (partial unique index), and Hibernate runs
        // the INSERTs of a flush before the UPDATEs. So the current one is ended and flushed first.
        course.endCurrentCoordinator(today());
        courses.flush();

        CourseCoordinator coordinator = course.assignCoordinator(professor, today());
        courses.flush();

        previous.ifPresent(ended -> publish(administratorId, OperationType.UPDATE, COURSE_COORDINATOR, ended.getId(),
                previousBefore, values(course, ended)));
        publish(administratorId, OperationType.CREATE, COURSE_COORDINATOR, coordinator.getId(), Map.of(), values(course, coordinator));
        return response(course);
    }

    // ---------------------------------------------------------------- helpers

    private Course findCourse(UUID courseId) {
        return courses.findById(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Curso não encontrado."));
    }

    /** Loads the informed shifts; an unknown id is a 404. Active/inactive is checked by the course. */
    private List<Shift> findShifts(Set<UUID> shiftIds) {
        List<Shift> found = shifts.findAllById(shiftIds);
        if (found.size() != shiftIds.size()) {
            throw new ResourceNotFoundException("Turno não encontrado.");
        }
        return found;
    }

    /** The acronym is unique inside the CA. Needs other records: service (D24). */
    private void checkAcronymIsFree(UUID centerId, String acronym, UUID currentCourseId) {
        boolean taken = currentCourseId == null
                ? courses.existsByCenterIdAndAcronymIgnoreCase(centerId, acronym)
                : courses.existsByCenterIdAndAcronymIgnoreCaseAndIdNot(centerId, acronym, currentCourseId);
        if (taken) {
            throw new ConflictException("acronym", "Já existe um curso com esta sigla neste CA.");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static CourseResponse response(Course course) {
        List<ShiftResponse> offered = course.getShifts().stream()
                .sorted(Comparator.comparing(Shift::getName))
                .map(ShiftService::response)
                .toList();
        List<CoordinatorResponse> history = course.getCoordinators().stream()
                .map(coordinator -> new CoordinatorResponse(coordinator.getId(),
                        coordinator.getProfessor().getId(), coordinator.getProfessor().getFullName(),
                        coordinator.getStartedAt(), coordinator.getEndedAt()))
                .toList();
        CoordinatorResponse current = history.stream()
                .filter(coordinator -> coordinator.endedAt() == null)
                .findFirst()
                .orElse(null);
        AcademicCenter center = course.getCenter();
        return new CourseResponse(course.getId(), center.getId(), center.getName(), course.getAcronym(),
                course.getDescription(), course.getRegisteredAt(), course.getStatus(), offered, current, history);
    }

    // ---------------------------------------------------------------- audit (RF021)

    /**
     * Publishes the audit event; the Audit module listens to it (AUD-01).
     *
     * <p>{@code administratorId} is the account of the logged-in administrator, read from the token by the
     * controller (RF021, EST-12).
     */
    private void publish(UUID administratorId, OperationType type, String entityType, UUID entityId,
                         Map<String, String> oldValues, Map<String, String> newValues) {
        events.publishEvent(new AuditEvent(administratorId, clock.instant(), type, entityType, entityId, oldValues, newValues));
    }

    private static Map<String, String> values(Course course) {
        String shiftNames = course.getShifts().stream()
                .map(Shift::getName)
                .sorted()
                .collect(Collectors.joining(", "));
        return auditMap(
                "centerId", course.getCenter().getId(),
                "acronym", course.getAcronym(),
                "description", course.getDescription(),
                "shifts", shiftNames,
                "registeredAt", course.getRegisteredAt(),
                "status", course.getStatus());
    }

    private static Map<String, String> values(Course course, CourseCoordinator coordinator) {
        return auditMap(
                "courseId", course.getId(),
                "professorId", coordinator.getProfessor().getId(),
                "startedAt", coordinator.getStartedAt(),
                "endedAt", coordinator.getEndedAt());
    }

    /** Builds the audit map from key/value pairs, skipping null values ({@code Map.copyOf} rejects them). */
    private static Map<String, String> auditMap(Object... keysAndValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            Object value = keysAndValues[i + 1];
            if (value != null) {
                map.put((String) keysAndValues[i], Objects.toString(value));
            }
        }
        return map;
    }
}
