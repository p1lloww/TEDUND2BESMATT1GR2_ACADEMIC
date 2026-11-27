package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.shared.web.PageResponse;
import br.edu.ucsal.as.scea.shared.persistence.Paging;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorSpecifications;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorStatusHistory;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Use cases of the professor (EST-04, DOC-01).
 *
 * <p>Requirements: RF015 to RF018, RN006, RN008, RN009, RN027, RNF017. Decisions: D04, D07, D15, D25,
 * D30. The rules that depend only on the professor are in {@link Professor} (D24); here stay the ones
 * that need other records (active CA, unique registration number and e-mail) and the {@link AuditEvent}
 * of every change (RF021).
 *
 * <p>The changes touch only the professor (EST-05): the access account lives in the identity-service and
 * the orchestrator calls both in the sagas ORQ-02 to ORQ-04. When the account step fails, the saga calls
 * the compensations here ({@link #removeAfterFailedRegistration}, {@link #restoreEmail},
 * {@link #reactivate}), each one a new audit entry: the log is never erased (D08, D55). The reads still
 * show the account id, through {@link AccountsApi} (EST-04).
 */
@Service
public class ProfessorService {

    private static final String PROFESSOR = "Professor";

    /** Reason in the history when a deactivation is undone (ORQ-04). */
    static final String DEACTIVATION_UNDONE = "Inativação desfeita: a conta de acesso não pôde ser bloqueada.";

    /** Reason in the audit log when a registration is undone (ORQ-02). */
    static final String REGISTRATION_UNDONE = "Cadastro desfeito: a conta de acesso não foi criada.";

    private final ProfessorRepository professors;
    private final AcademicCenterRepository centers;
    private final AccountsApi accounts;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ProfessorService(ProfessorRepository professors, AcademicCenterRepository centers, AccountsApi accounts,
                            ApplicationEventPublisher events, Clock clock) {
        this.professors = professors;
        this.centers = centers;
        this.accounts = accounts;
        this.events = events;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- queries

    /** Lists the professors ordered by name, optionally filtered by CA and status. */
    @Transactional(readOnly = true)
    public PageResponse<ProfessorResponse> search(String name, String registrationNumber, UUID centerId,
                                                  RegistrationStatus status, int page, int size) {
        Page<Professor> found = professors.findAll(
                ProfessorSpecifications.filter(name, registrationNumber, centerId, status),
                Paging.of(page, size, "fullName"));
        // The accounts of the whole page in one query, not one per professor (EST-11).
        Map<UUID, UUID> accountIds = accounts.findAccountIds(
                found.getContent().stream().map(Professor::getId).collect(Collectors.toSet()));
        return PageResponse.of(found, professor -> response(professor, accountIds.get(professor.getId())));
    }

    @Transactional(readOnly = true)
    public ProfessorResponse get(UUID professorId) {
        return response(findProfessor(professorId));
    }

    // ---------------------------------------------------------------- changes (steps of the sagas)

    /**
     * Registers an active professor with today's date in an active CA (RF015, RN006, RN008), without the
     * access account: the saga ORQ-02 creates it next in the identity-service and, if it fails, calls
     * {@link #removeAfterFailedRegistration}.
     */
    @Transactional
    public ProfessorResponse register(UUID administratorId, CreateProfessorRequest request) {
        AcademicCenter center = centers.findById(request.centerId())
                .orElseThrow(() -> new ResourceNotFoundException("CA não encontrado."));
        center.requireActiveForNewLinks();
        checkRegistrationNumberIsFree(request.registrationNumber(), null);
        checkEmailIsFree(request.email(), null);

        Professor professor = professors.saveAndFlush(new Professor(request.registrationNumber(),
                request.fullName(), request.email(), request.phone(), center, today()));

        publish(administratorId, OperationType.CREATE, professor.getId(), Map.of(), values(professor));
        return response(professor, null);
    }

    /**
     * Changes the data of the professor (RF016); the CA is fixed (D30). The answer carries the e-mail it
     * had: the saga ORQ-03 changes the login when it differs and restores it here if the account refuses.
     */
    @Transactional
    public UpdatedProfessorResponse update(UUID administratorId, UUID professorId, UpdateProfessorRequest request) {
        Professor professor = findProfessor(professorId);
        checkRegistrationNumberIsFree(request.registrationNumber(), professorId);
        checkEmailIsFree(request.email(), professorId);

        Map<String, String> before = values(professor);
        String previousEmail = professor.getEmail();
        professor.update(request.registrationNumber(), request.fullName(), request.email(), request.phone());
        professors.saveAndFlush(professor);

        publish(administratorId, OperationType.UPDATE, professorId, before, values(professor));
        return new UpdatedProfessorResponse(response(professor), previousEmail);
    }

    /**
     * Deactivates the professor with the reason in the history (RF017, RN009). Nothing is deleted (D07).
     * The saga ORQ-04 then blocks the account (RN028) and, if it fails, calls {@link #reactivate}.
     */
    @Transactional
    public ProfessorResponse deactivate(UUID administratorId, UUID professorId, String reason) {
        Professor professor = findProfessor(professorId);
        Map<String, String> before = values(professor);
        ProfessorStatusHistory entry = professor.deactivate(reason, administratorId, clock.instant());
        professors.saveAndFlush(professor);

        Map<String, String> after = new LinkedHashMap<>(values(professor));
        after.put("reason", entry.getReason());
        publish(administratorId, OperationType.DEACTIVATE, professorId, before, after);
        return response(professor);
    }

    // ---------------------------------------------------------------- compensations (EST-05, D55)

    /**
     * Undoes a registration whose account was not created (ORQ-02): removes the professor, which nothing
     * references yet. Refused for a professor with history or coordination, so it never erases real data.
     * The CREATE entry of the log stays; this one says it was undone (D08).
     */
    @Transactional
    public void removeAfterFailedRegistration(UUID administratorId, UUID professorId) {
        Professor professor = findProfessor(professorId);
        professor.requireRemovableAfterFailedRegistration();
        if (professors.hasCoordination(professorId)) {
            throw new BusinessRuleException("O docente coordena ou coordenou um CA ou curso e não pode ser removido.");
        }
        Map<String, String> before = values(professor);
        professors.delete(professor);
        professors.flush();

        publish(administratorId, OperationType.UPDATE, professorId, before,
                auditMap("status", "REMOVED", "reason", REGISTRATION_UNDONE));
    }

    /** Undoes the e-mail of an edition the account refused (ORQ-03): the professor gets back the one it had. */
    @Transactional
    public ProfessorResponse restoreEmail(UUID administratorId, UUID professorId, String previousEmail) {
        Professor professor = findProfessor(professorId);
        checkEmailIsFree(previousEmail, professorId);
        Map<String, String> before = values(professor);
        professor.restoreEmail(previousEmail);
        professors.saveAndFlush(professor);

        publish(administratorId, OperationType.UPDATE, professorId, before, values(professor));
        return response(professor);
    }

    /** Undoes a deactivation whose account could not be blocked (ORQ-04), with a new entry in the history. */
    @Transactional
    public ProfessorResponse reactivate(UUID administratorId, UUID professorId) {
        Professor professor = findProfessor(professorId);
        Map<String, String> before = values(professor);
        ProfessorStatusHistory entry = professor.reactivate(DEACTIVATION_UNDONE, administratorId, clock.instant());
        professors.saveAndFlush(professor);

        Map<String, String> after = new LinkedHashMap<>(values(professor));
        after.put("reason", entry.getReason());
        publish(administratorId, OperationType.UPDATE, professorId, before, after);
        return response(professor);
    }

    // ---------------------------------------------------------------- helpers

    private Professor findProfessor(UUID professorId) {
        return professors.findById(professorId)
                .orElseThrow(() -> new ResourceNotFoundException("Docente não encontrado."));
    }

    private void checkRegistrationNumberIsFree(String registrationNumber, UUID currentProfessorId) {
        String number = registrationNumber.strip();
        boolean taken = currentProfessorId == null
                ? professors.existsByRegistrationNumber(number)
                : professors.existsByRegistrationNumberAndIdNot(number, currentProfessorId);
        if (taken) {
            throw new ConflictException("registrationNumber", "Já existe um docente com esta matrícula.");
        }
    }

    /**
     * The e-mail is unique among professors, ignoring case (RN027). The account checks it again
     * among the logins, which also covers the initial administrator (D15).
     */
    private void checkEmailIsFree(String email, UUID currentProfessorId) {
        String address = email.strip();
        boolean taken = currentProfessorId == null
                ? professors.existsByEmailIgnoreCase(address)
                : professors.existsByEmailIgnoreCaseAndIdNot(address, currentProfessorId);
        if (taken) {
            throw new ConflictException("email", "Já existe um docente com este e-mail.");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Response with the id of the account, from Identity (D16, EST-11). */
    private ProfessorResponse response(Professor professor) {
        return response(professor, accounts.findAccountIds(Set.of(professor.getId())).get(professor.getId()));
    }

    private static ProfessorResponse response(Professor professor, UUID accountId) {
        List<ProfessorStatusResponse> history = professor.getStatusHistory().stream()
                .map(entry -> new ProfessorStatusResponse(entry.getId(), entry.getStatus(), entry.getReason(),
                        entry.getChangedAt(), entry.getChangedByAccountId()))
                .toList();
        AcademicCenter center = professor.getCenter();
        return new ProfessorResponse(professor.getId(), accountId, center.getId(), center.getName(),
                professor.getRegistrationNumber(), professor.getFullName(), professor.getEmail(),
                professor.getPhone(), professor.getRegisteredAt(), professor.getStatus(), history);
    }

    // ---------------------------------------------------------------- audit (RF021)

    /** Publishes the audit event with the administrator's account; the Audit module listens to it (AUD-01). */
    private void publish(UUID administratorId, OperationType type, UUID professorId,
                         Map<String, String> oldValues, Map<String, String> newValues) {
        events.publishEvent(new AuditEvent(administratorId, clock.instant(), type, PROFESSOR, professorId,
                oldValues, newValues));
    }

    private static Map<String, String> values(Professor professor) {
        return auditMap(
                "centerId", professor.getCenter().getId(),
                "registrationNumber", professor.getRegistrationNumber(),
                "fullName", professor.getFullName(),
                "email", professor.getEmail(),
                "phone", professor.getPhone(),
                "registeredAt", professor.getRegisteredAt(),
                "status", professor.getStatus());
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
