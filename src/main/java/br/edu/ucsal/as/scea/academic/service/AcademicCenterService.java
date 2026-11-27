package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.shared.web.PageResponse;
import br.edu.ucsal.as.scea.shared.persistence.Paging;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterSpecifications;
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
import br.edu.ucsal.as.scea.academic.service.dto.CoordinatorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.CreateAcademicCenterRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateAcademicCenterRequest;
import br.edu.ucsal.as.scea.shared.audit.AuditEvent;
import br.edu.ucsal.as.scea.shared.audit.OperationType;
import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import br.edu.ucsal.as.scea.shared.exception.ConflictException;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Use cases of the Academic Center and its coordinator (EST-02, DOC-01).
 *
 * <p>Requirements: RF009 to RF011, RN003, RN004, RN007, RN008. Decisions: D05, D07, D19, D24, D27, D28.
 * The rules that depend only on the CA are in {@link AcademicCenter} (D24); here stay the ones that
 * need other records (active IES, unique name in the IES, the professor), the transaction and the
 * {@link AuditEvent} of every change (RF021).
 */
@Service
public class AcademicCenterService {

    private static final String ACADEMIC_CENTER = "AcademicCenter";
    private static final String CENTER_COORDINATOR = "CenterCoordinator";

    private final AcademicCenterRepository centers;
    private final InstitutionRepository institutions;
    private final ProfessorRepository professors;
    private final CourseRepository courses;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final CenterSpacesQuery centerSpacesQuery;

    public AcademicCenterService(AcademicCenterRepository centers, InstitutionRepository institutions,
                                 ProfessorRepository professors, CourseRepository courses,
                                 ApplicationEventPublisher events, Clock clock, CenterSpacesQuery centerSpacesQuery) {
        this.centers = centers;
        this.institutions = institutions;
        this.professors = professors;
        this.courses = courses;
        this.events = events;
        this.clock = clock;
        this.centerSpacesQuery = centerSpacesQuery;
    }

    // ---------------------------------------------------------------- queries

    /** Lists the CAs ordered by name, optionally filtered by IES and status. */
    @Transactional(readOnly = true)
    public PageResponse<AcademicCenterResponse> search(String name, UUID institutionId, RegistrationStatus status,
                                                       int page, int size) {
        return PageResponse.of(
                centers.findAll(AcademicCenterSpecifications.filter(name, institutionId, status),
                        Paging.of(page, size, "name")),
                AcademicCenterService::response);
    }

    @Transactional(readOnly = true)
    public AcademicCenterResponse get(UUID centerId) {
        return response(findCenter(centerId));
    }

    // ---------------------------------------------------------------- CA

    /** Registers an active CA with today's date in an active IES (RF009, RN003, RN008). */
    @Transactional
    public AcademicCenterResponse create(UUID administratorId, CreateAcademicCenterRequest request) {
        Institution institution = findInstitution(request.institutionId());
        institution.requireActiveForNewLinks();
        checkNameIsFree(request.institutionId(), request.name(), null);

        AcademicCenter center = centers.saveAndFlush(new AcademicCenter(
                institution, request.name(), request.centralEmail(), request.centralPhone(), today()));
        publish(administratorId, OperationType.CREATE, ACADEMIC_CENTER, center.getId(), Map.of(), values(center));
        return response(center);
    }

    /**
     * Changes the registration data of the CA (RF010). The IES is not editable (D27), so an inactive
     * IES does not block the edit: no new link is created.
     */
    @Transactional
    public AcademicCenterResponse update(UUID administratorId, UUID centerId, UpdateAcademicCenterRequest request) {
        AcademicCenter center = findCenter(centerId);
        checkNameIsFree(center.getInstitution().getId(), request.name(), centerId);

        Map<String, String> before = values(center);
        center.update(request.name(), request.centralEmail(), request.centralPhone());
        publish(administratorId, OperationType.UPDATE, ACADEMIC_CENTER, centerId, before, values(center));
        return response(center);
    }

    /**
     * Deactivates the CA (RF011). Nothing is deleted (D07, RN007). Refused while the CA has active
     * professors (deactivated first, each with its reason, RN009), active courses (EST-03) or active
     * spaces (ESP-01, deactivated by the collaborator with the reason, RF029): no cascade (D28).
     */
    @Transactional
    public AcademicCenterResponse deactivate(UUID administratorId, UUID centerId) {
        AcademicCenter center = findCenter(centerId);
        long activeProfessors = professors.countByCenterIdAndStatus(centerId, RegistrationStatus.ACTIVE);
        if (activeProfessors > 0) {
            throw new BusinessRuleException("O CA tem docentes ativos (" + activeProfessors
                    + "). Inative-os antes de inativar o CA.");
        }
        long activeCourses = courses.countByCenterIdAndStatus(centerId, RegistrationStatus.ACTIVE);
        if (activeCourses > 0) {
            throw new BusinessRuleException("O CA tem cursos ativos (" + activeCourses
                    + "). Inative-os antes de inativar o CA.");
        }
        if (centerSpacesQuery.hasActiveSpaces(centerId)) {
            throw new BusinessRuleException("O CA tem espaços acadêmicos ativos. Inative-os antes de inativar o CA.");
        }
        Map<String, String> before = values(center);
        center.deactivate();
        publish(administratorId, OperationType.DEACTIVATE, ACADEMIC_CENTER, centerId, before, values(center));
        return response(center);
    }

    // ---------------------------------------------------------------- coordinator

    /**
     * Appoints the coordinator of the CA, an active professor of the same CA (RF009, RN004, D19).
     * The current one, if any, is ended today and stays in the history.
     */
    @Transactional
    public AcademicCenterResponse assignCoordinator(UUID administratorId, UUID centerId, AssignCoordinatorRequest request) {
        AcademicCenter center = findCenter(centerId);
        Professor professor = professors.findById(request.professorId())
                .orElseThrow(() -> new ResourceNotFoundException("Docente não encontrado."));
        center.checkCanAssignCoordinator(professor);

        Optional<CenterCoordinator> previous = center.currentCoordinator();
        Map<String, String> previousBefore = previous.map(old -> values(center, old)).orElse(null);
        // The database allows only one current coordinator (partial unique index), and Hibernate runs
        // the INSERTs of a flush before the UPDATEs. So the current one is ended and flushed first.
        center.endCurrentCoordinator(today());
        centers.flush();

        CenterCoordinator coordinator = center.assignCoordinator(professor, today());
        centers.flush();

        previous.ifPresent(ended -> publish(administratorId, OperationType.UPDATE, CENTER_COORDINATOR, ended.getId(),
                previousBefore, values(center, ended)));
        publish(administratorId, OperationType.CREATE, CENTER_COORDINATOR, coordinator.getId(), Map.of(), values(center, coordinator));
        return response(center);
    }

    // ---------------------------------------------------------------- helpers

    private AcademicCenter findCenter(UUID centerId) {
        return centers.findById(centerId)
                .orElseThrow(() -> new ResourceNotFoundException("CA não encontrado."));
    }

    private Institution findInstitution(UUID institutionId) {
        return institutions.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("IES não encontrada."));
    }

    /** The name is unique inside the IES. Needs other records: service (D24). */
    private void checkNameIsFree(UUID institutionId, String name, UUID currentCenterId) {
        boolean taken = currentCenterId == null
                ? centers.existsByInstitutionIdAndNameIgnoreCase(institutionId, name)
                : centers.existsByInstitutionIdAndNameIgnoreCaseAndIdNot(institutionId, name, currentCenterId);
        if (taken) {
            throw new ConflictException("name", "Já existe um CA com este nome nesta IES.");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static AcademicCenterResponse response(AcademicCenter center) {
        List<CoordinatorResponse> history = center.getCoordinators().stream()
                .map(coordinator -> new CoordinatorResponse(coordinator.getId(),
                        coordinator.getProfessor().getId(), coordinator.getProfessor().getFullName(),
                        coordinator.getStartedAt(), coordinator.getEndedAt()))
                .toList();
        CoordinatorResponse current = history.stream()
                .filter(coordinator -> coordinator.endedAt() == null)
                .findFirst()
                .orElse(null);
        Institution institution = center.getInstitution();
        return new AcademicCenterResponse(center.getId(), institution.getId(), institution.getAcronym(),
                center.getName(), center.getCentralEmail(), center.getCentralPhone(),
                center.getRegisteredAt(), center.getStatus(), current, history);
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

    private static Map<String, String> values(AcademicCenter center) {
        return auditMap(
                "institutionId", center.getInstitution().getId(),
                "name", center.getName(),
                "centralEmail", center.getCentralEmail(),
                "centralPhone", center.getCentralPhone(),
                "registeredAt", center.getRegisteredAt(),
                "status", center.getStatus());
    }

    private static Map<String, String> values(AcademicCenter center, CenterCoordinator coordinator) {
        return auditMap(
                "centerId", center.getId(),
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
