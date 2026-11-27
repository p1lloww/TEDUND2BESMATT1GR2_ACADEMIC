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
import br.edu.ucsal.as.scea.academic.service.dto.CreatedProfessorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorStatusResponse;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateProfessorRequest;
import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import br.edu.ucsal.as.scea.identity.api.CreateAccountCommand;
import br.edu.ucsal.as.scea.identity.api.CreatedAccount;
import br.edu.ucsal.as.scea.identity.api.LinkDelivery;
import br.edu.ucsal.as.scea.shared.audit.AuditEvent;
import br.edu.ucsal.as.scea.shared.audit.OperationType;
import br.edu.ucsal.as.scea.shared.exception.ConflictException;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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
 * <p>Requirements: RF015 to RF018, RN006, RN008, RN009, RN027 to RN029, RNF017. Decisions: D04,
 * D07, D15, D25, D30. The rules that depend only on the professor are in {@link Professor} (D24);
 * here stay the ones that need other records (active CA, unique registration number and e-mail),
 * the access account through the public API of Identity and Access, in the same transaction (D15,
 * D16), and the {@link AuditEvent} of every change (RF021).
 *
 * <p>When the account refuses an operation (e.g. the new e-mail is already the login of another
 * account), its exception leaves this transaction and undoes the whole operation.
 */
@Service
public class ProfessorService {

    private static final String PROFESSOR = "Professor";

    private final ProfessorRepository professors;
    private final AcademicCenterRepository centers;
    private final AccountsApi accounts;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate transactions;

    public ProfessorService(ProfessorRepository professors, AcademicCenterRepository centers, AccountsApi accounts,
                            ApplicationEventPublisher events, Clock clock, TransactionTemplate transactions) {
        this.professors = professors;
        this.centers = centers;
        this.accounts = accounts;
        this.events = events;
        this.clock = clock;
        this.transactions = transactions;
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

    // ---------------------------------------------------------------- changes

    /**
     * Registers an active professor with today's date in an active CA (RF015, RN006, RN008) and
     * creates the access account, without password, in the same transaction (D15, D25). The
     * invitation goes to the e-mail after the commit (RN029).
     *
     * <p>The answer says whether the invitation left (IDA-11). The registration commits first,
     * without waiting for the SMTP, and only then is the outcome read. A failed sending does not
     * undo the registration (RN029): the administrator resends the invitation (RF049).
     *
     * <p>Do not call this inside another transaction: the registration would join it, the commit
     * would not have happened yet when the outcome is read, and {@code emailSent} would be
     * {@code false} for an e-mail that leaves right after.
     */
    public CreatedProfessorResponse create(UUID administratorId, CreateProfessorRequest request) {
        Registration registration = transactions.execute(status -> register(administratorId, request));
        return new CreatedProfessorResponse(registration.professor(), registration.accountId(),
                registration.email(), registration.invitation().wasSent());
    }

    /** What the registration transaction leaves for the answer, once it has committed. */
    private record Registration(ProfessorResponse professor, UUID accountId, String email, LinkDelivery invitation) {
    }

    private Registration register(UUID administratorId, CreateProfessorRequest request) {
        AcademicCenter center = centers.findById(request.centerId())
                .orElseThrow(() -> new ResourceNotFoundException("CA não encontrado."));
        center.requireActiveForNewLinks();
        checkRegistrationNumberIsFree(request.registrationNumber(), null);
        checkEmailIsFree(request.email(), null);

        Professor professor = professors.saveAndFlush(new Professor(request.registrationNumber(),
                request.fullName(), request.email(), request.phone(), center, today()));
        CreatedAccount account = accounts.createForProfessor(
                new CreateAccountCommand(professor.getId(), professor.getEmail()));

        publish(administratorId, OperationType.CREATE, professor.getId(), Map.of(), values(professor));
        return new Registration(response(professor, account.accountId()), account.accountId(),
                professor.getEmail(), account.invitation());
    }

    /**
     * Changes the data of the professor (RF016). A new e-mail also changes the login of the
     * account in the same transaction (RN027, D15); the CA is fixed (D30).
     */
    @Transactional
    public ProfessorResponse update(UUID administratorId, UUID professorId, UpdateProfessorRequest request) {
        Professor professor = findProfessor(professorId);
        checkRegistrationNumberIsFree(request.registrationNumber(), professorId);
        checkEmailIsFree(request.email(), professorId);

        Map<String, String> before = values(professor);
        boolean emailChanged = professor.isEmailChangedTo(request.email());
        professor.update(request.registrationNumber(), request.fullName(), request.email(), request.phone());
        professors.saveAndFlush(professor);
        if (emailChanged) {
            accounts.updateLogin(professorId, professor.getEmail());
        }

        publish(administratorId, OperationType.UPDATE, professorId, before, values(professor));
        return response(professor);
    }

    /**
     * Deactivates the professor with the reason in the history (RF017, RN009) and blocks the
     * login of the account, revoking its pending links (RN028, D25). Nothing is deleted (D07).
     */
    @Transactional
    public ProfessorResponse deactivate(UUID administratorId, UUID professorId, String reason) {
        Professor professor = findProfessor(professorId);
        Map<String, String> before = values(professor);
        ProfessorStatusHistory entry = professor.deactivate(reason, administratorId, clock.instant());
        professors.saveAndFlush(professor);
        accounts.deactivateAccount(professorId);

        Map<String, String> after = new LinkedHashMap<>(values(professor));
        after.put("reason", entry.getReason());
        publish(administratorId, OperationType.DEACTIVATE, professorId, before, after);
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
