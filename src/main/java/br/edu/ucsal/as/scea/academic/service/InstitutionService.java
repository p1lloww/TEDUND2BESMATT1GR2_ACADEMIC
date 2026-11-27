package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.shared.web.PageResponse;
import br.edu.ucsal.as.scea.shared.persistence.Paging;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionSpecifications;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionRepository;
import br.edu.ucsal.as.scea.academic.persistence.ProRectorate;
import br.edu.ucsal.as.scea.academic.persistence.ProRectorateAppointment;
import br.edu.ucsal.as.scea.academic.persistence.Rector;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.dto.AppointProRectorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.AppointRectorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.AppointmentResponse;
import br.edu.ucsal.as.scea.academic.service.dto.CreateInstitutionRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProRectorateRequest;
import br.edu.ucsal.as.scea.academic.service.dto.InstitutionDetailsResponse;
import br.edu.ucsal.as.scea.academic.service.dto.InstitutionSummaryResponse;
import br.edu.ucsal.as.scea.academic.service.dto.ProRectorateResponse;
import br.edu.ucsal.as.scea.academic.service.dto.RenameProRectorateRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateInstitutionRequest;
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
 * Use cases of the IES, its rector and its pro-rectorates (EST-01, DOC-01).
 *
 * <p>Requirements: RF004 to RF008, RN001, RN002, RN007, RN008. Decisions: D04, D07, D24, D28.
 * The rules that depend only on the IES are in {@link Institution} (D24); here stay the ones that
 * need other records (unique acronym, no active CA on deactivation, D28), the transaction and the
 * {@link AuditEvent} of every change (RF021).
 */
@Service
public class InstitutionService {

    private static final String INSTITUTION = "Institution";
    private static final String RECTOR = "Rector";
    private static final String PRO_RECTORATE = "ProRectorate";
    private static final String PRO_RECTORATE_APPOINTMENT = "ProRectorateAppointment";

    private final InstitutionRepository institutions;
    private final AcademicCenterRepository centers;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public InstitutionService(InstitutionRepository institutions, AcademicCenterRepository centers,
                              ApplicationEventPublisher events, Clock clock) {
        this.institutions = institutions;
        this.centers = centers;
        this.events = events;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- queries

    /**
     * Lists the IES with the filters of RF020 (name, acronym and status, all optional), page by page,
     * ordered by acronym (EST-05).
     */
    @Transactional(readOnly = true)
    public PageResponse<InstitutionSummaryResponse> search(String name, String acronym, RegistrationStatus status,
                                                           int page, int size) {
        return PageResponse.of(
                institutions.findAll(InstitutionSpecifications.filter(name, acronym, status),
                        Paging.of(page, size, "acronym")),
                institution -> new InstitutionSummaryResponse(
                        institution.getId(), institution.getAcronym(), institution.getName(),
                        institution.getCentralEmail(), institution.getCentralPhone(),
                        institution.getRegisteredAt(), institution.getStatus(),
                        institution.currentRector().map(Rector::getName).orElse(null)));
    }

    @Transactional(readOnly = true)
    public InstitutionDetailsResponse get(UUID institutionId) {
        return details(findInstitution(institutionId));
    }

    // ---------------------------------------------------------------- IES

    /** Registers an active IES with today's date (RF004) and, if informed, its rector (RF005). */
    @Transactional
    public InstitutionDetailsResponse create(UUID administratorId, CreateInstitutionRequest request) {
        checkAcronymIsFree(request.acronym(), null);
        Institution institution = new Institution(
                request.acronym(), request.name(), request.centralEmail(), request.centralPhone(), today());
        Rector rector = request.rectorName() == null ? null : institution.appointRector(request.rectorName(), today());
        institutions.saveAndFlush(institution);

        publish(administratorId, OperationType.CREATE, INSTITUTION, institution.getId(), Map.of(), values(institution));
        if (rector != null) {
            publish(administratorId, OperationType.CREATE, RECTOR, rector.getId(), Map.of(), values(institution, rector));
        }
        return details(institution);
    }

    /** Changes the registration data of the IES (RF007). */
    @Transactional
    public InstitutionDetailsResponse update(UUID administratorId, UUID institutionId, UpdateInstitutionRequest request) {
        Institution institution = findInstitution(institutionId);
        checkAcronymIsFree(request.acronym(), institutionId);

        Map<String, String> before = values(institution);
        institution.update(request.acronym(), request.name(), request.centralEmail(), request.centralPhone());
        publish(administratorId, OperationType.UPDATE, INSTITUTION, institutionId, before, values(institution));
        return details(institution);
    }

    /**
     * Deactivates the IES (RF008). Nothing is deleted (D07, RN007). Refused while the IES has active
     * CAs: they are deactivated first, bottom up (D28).
     */
    @Transactional
    public InstitutionDetailsResponse deactivate(UUID administratorId, UUID institutionId) {
        Institution institution = findInstitution(institutionId);
        checkNoActiveCenters(institutionId);
        Map<String, String> before = values(institution);
        institution.deactivate();
        publish(administratorId, OperationType.DEACTIVATE, INSTITUTION, institutionId, before, values(institution));
        return details(institution);
    }

    // ---------------------------------------------------------------- rector

    /**
     * Appoints a new rector. The current one is ended today and stays in the history (RN001).
     * An inactive IES does not receive new appointments (RN008).
     */
    @Transactional
    public InstitutionDetailsResponse appointRector(UUID administratorId, UUID institutionId, AppointRectorRequest request) {
        Institution institution = findInstitution(institutionId);
        institution.checkCanAppointRector(request.name());

        Optional<Rector> previous = institution.currentRector();
        Map<String, String> previousBefore = previous.map(rector -> values(institution, rector)).orElse(null);
        // The database allows only one current rector (partial unique index), and Hibernate runs the
        // INSERTs of a flush before the UPDATEs. So the current rector is ended and flushed first.
        institution.endCurrentRector(today());
        institutions.flush();

        Rector rector = institution.appointRector(request.name(), today());
        institutions.flush();

        previous.ifPresent(ended ->
                publish(administratorId, OperationType.UPDATE, RECTOR, ended.getId(), previousBefore, values(institution, ended)));
        publish(administratorId, OperationType.CREATE, RECTOR, rector.getId(), Map.of(), values(institution, rector));
        return details(institution);
    }

    // ---------------------------------------------------------------- pro-rectorates

    /** Creates a pro-rectorate with its pro-rector (RF006, D04). */
    @Transactional
    public InstitutionDetailsResponse addProRectorate(UUID administratorId, UUID institutionId, CreateProRectorateRequest request) {
        Institution institution = findInstitution(institutionId);
        ProRectorate proRectorate = institution.addProRectorate(request.name(), request.proRectorName(), today());
        institutions.flush();

        ProRectorateAppointment appointment = proRectorate.currentAppointment().orElseThrow();
        publish(administratorId, OperationType.CREATE, PRO_RECTORATE, proRectorate.getId(), Map.of(), values(institution, proRectorate));
        publish(administratorId, OperationType.CREATE, PRO_RECTORATE_APPOINTMENT, appointment.getId(), Map.of(),
                values(proRectorate, appointment));
        return details(institution);
    }

    /** Renames a pro-rectorate (RF007). */
    @Transactional
    public InstitutionDetailsResponse renameProRectorate(UUID administratorId, UUID institutionId, UUID proRectorateId,
                                                         RenameProRectorateRequest request) {
        Institution institution = findInstitution(institutionId);
        Map<String, String> before = values(institution, institution.proRectorate(proRectorateId));
        ProRectorate proRectorate = institution.renameProRectorate(proRectorateId, request.name());
        publish(administratorId, OperationType.UPDATE, PRO_RECTORATE, proRectorateId, before, values(institution, proRectorate));
        return details(institution);
    }

    /**
     * Appoints a new pro-rector. The current one is ended today and stays in the history (RN002).
     * Inactive IES and inactive pro-rectorates do not receive new appointments (RN008).
     */
    @Transactional
    public InstitutionDetailsResponse appointProRector(UUID administratorId, UUID institutionId, UUID proRectorateId,
                                                       AppointProRectorRequest request) {
        Institution institution = findInstitution(institutionId);
        institution.requireActiveForNewLinks();
        ProRectorate proRectorate = institution.proRectorate(proRectorateId);
        proRectorate.checkCanAppointProRector(request.name());

        Optional<ProRectorateAppointment> previous = proRectorate.currentAppointment();
        Map<String, String> previousBefore = previous.map(old -> values(proRectorate, old)).orElse(null);
        // Same reason as in appointRector: end and flush the current appointment before the insert.
        proRectorate.endCurrentAppointment(today());
        institutions.flush();

        ProRectorateAppointment appointment = proRectorate.appointProRector(request.name(), today());
        institutions.flush();

        previous.ifPresent(ended -> publish(administratorId, OperationType.UPDATE, PRO_RECTORATE_APPOINTMENT, ended.getId(),
                previousBefore, values(proRectorate, ended)));
        publish(administratorId, OperationType.CREATE, PRO_RECTORATE_APPOINTMENT, appointment.getId(), Map.of(),
                values(proRectorate, appointment));
        return details(institution);
    }

    /** Deactivates a pro-rectorate (D07). Its appointment history is kept. */
    @Transactional
    public InstitutionDetailsResponse deactivateProRectorate(UUID administratorId, UUID institutionId, UUID proRectorateId) {
        Institution institution = findInstitution(institutionId);
        ProRectorate proRectorate = institution.proRectorate(proRectorateId);
        Map<String, String> before = values(institution, proRectorate);
        proRectorate.deactivate();
        publish(administratorId, OperationType.DEACTIVATE, PRO_RECTORATE, proRectorateId, before, values(institution, proRectorate));
        return details(institution);
    }

    // ---------------------------------------------------------------- helpers

    private Institution findInstitution(UUID institutionId) {
        return institutions.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("IES não encontrada."));
    }

    /** The acronym identifies the IES, so it is unique ignoring case. Needs other records: service (D24). */
    private void checkAcronymIsFree(String acronym, UUID currentInstitutionId) {
        boolean taken = currentInstitutionId == null
                ? institutions.existsByAcronymIgnoreCase(acronym)
                : institutions.existsByAcronymIgnoreCaseAndIdNot(acronym, currentInstitutionId);
        if (taken) {
            throw new ConflictException("acronym", "Já existe uma IES com esta sigla.");
        }
    }

    /** D28: no cascade; the active CAs are listed so the administrator knows what to deactivate first. */
    private void checkNoActiveCenters(UUID institutionId) {
        List<String> active = centers.findByInstitutionIdAndStatusOrderByNameAsc(institutionId, RegistrationStatus.ACTIVE)
                .stream().map(AcademicCenter::getName).toList();
        if (!active.isEmpty()) {
            throw new BusinessRuleException("A IES tem CAs ativos (" + String.join(", ", active)
                    + "). Inative-os antes de inativar a IES.");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private InstitutionDetailsResponse details(Institution institution) {
        List<AppointmentResponse> rectorHistory = institution.getRectors().stream()
                .map(rector -> new AppointmentResponse(
                        rector.getId(), rector.getName(), rector.getStartedAt(), rector.getEndedAt()))
                .toList();
        AppointmentResponse currentRector = rectorHistory.stream()
                .filter(rector -> rector.endedAt() == null)
                .findFirst()
                .orElse(null);
        List<ProRectorateResponse> proRectorates = institution.getProRectorates().stream()
                .map(InstitutionService::proRectorateResponse)
                .sorted((a, b) -> a.name().compareToIgnoreCase(b.name()))
                .toList();

        return new InstitutionDetailsResponse(
                institution.getId(), institution.getAcronym(), institution.getName(),
                institution.getCentralEmail(), institution.getCentralPhone(),
                institution.getRegisteredAt(), institution.getStatus(),
                currentRector, rectorHistory, proRectorates);
    }

    private static ProRectorateResponse proRectorateResponse(ProRectorate proRectorate) {
        List<AppointmentResponse> history = proRectorate.getAppointments().stream()
                .map(appointment -> new AppointmentResponse(appointment.getId(), appointment.getProRectorName(),
                        appointment.getStartedAt(), appointment.getEndedAt()))
                .toList();
        AppointmentResponse current = history.stream()
                .filter(appointment -> appointment.endedAt() == null)
                .findFirst()
                .orElse(null);
        return new ProRectorateResponse(proRectorate.getId(), proRectorate.getName(), proRectorate.getStatus(),
                current, history);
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

    private static Map<String, String> values(Institution institution) {
        return auditMap(
                "acronym", institution.getAcronym(),
                "name", institution.getName(),
                "centralEmail", institution.getCentralEmail(),
                "centralPhone", institution.getCentralPhone(),
                "registeredAt", institution.getRegisteredAt(),
                "status", institution.getStatus());
    }

    private static Map<String, String> values(Institution institution, Rector rector) {
        return auditMap(
                "institutionId", institution.getId(),
                "name", rector.getName(),
                "startedAt", rector.getStartedAt(),
                "endedAt", rector.getEndedAt());
    }

    private static Map<String, String> values(Institution institution, ProRectorate proRectorate) {
        return auditMap(
                "institutionId", institution.getId(),
                "name", proRectorate.getName(),
                "status", proRectorate.getStatus());
    }

    private static Map<String, String> values(ProRectorate proRectorate, ProRectorateAppointment appointment) {
        return auditMap(
                "proRectorateId", proRectorate.getId(),
                "proRectorName", appointment.getProRectorName(),
                "startedAt", appointment.getStartedAt(),
                "endedAt", appointment.getEndedAt());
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
