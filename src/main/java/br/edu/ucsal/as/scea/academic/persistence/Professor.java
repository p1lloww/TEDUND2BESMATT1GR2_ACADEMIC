package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Professor of an Academic Center (RF015 to RF018, RN006, RN009, DOC-01).
 *
 * <p>Belongs to one CA, fixed after registration (D30), and originates the access account (D15,
 * D25), which the saga of the orchestrator creates in the identity-service (ORQ-02). Composes its status
 * history: every deactivation records the reason, the date and the administrator (RN009). Following
 * D24, the rules that depend only on the professor are here; the ones that need other records
 * (active CA, unique e-mail and registration number) stay in the service. There is no delete (D07),
 * except undoing a registration whose account was not created (EST-05).
 *
 * <p>{@code @BatchSize}: the coordinators of a list of CAs load their professors in batches, not
 * one query per professor.
 */
@Entity
@Table(name = "academic_professor")
@BatchSize(size = 50)
public class Professor {

    /** Size of {@code academic_professor_status_history.reason}. */
    public static final int REASON_MAX_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "registration_number", nullable = false, length = 30)
    private String registrationNumber;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    /** Contact e-mail and login of the account (RN027). Personal data: administrator only (RNF017). */
    @Column(name = "email", nullable = false, length = 254)
    private String email;

    /** Personal data: administrator only (RNF017). */
    @Column(name = "phone", nullable = false, length = 20)
    private String phone;

    /** Every professor belongs to exactly one CA (RN006). Not editable after registration (D30). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "center_id", nullable = false, updatable = false)
    private AcademicCenter center;

    @Column(name = "registered_at", nullable = false)
    private LocalDate registeredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private RegistrationStatus status;

    @OneToMany(cascade = CascadeType.ALL)
    @JoinColumn(name = "professor_id", nullable = false, updatable = false)
    @OrderBy("changedAt DESC")
    @BatchSize(size = 50)
    private List<ProfessorStatusHistory> statusHistory = new ArrayList<>();

    /** For JPA only. */
    protected Professor() {
    }

    /** New professor: active and registered on the given date (RF015). */
    public Professor(String registrationNumber, String fullName, String email, String phone,
                     AcademicCenter center, LocalDate registeredAt) {
        this.center = Objects.requireNonNull(center, "center");
        this.registeredAt = Objects.requireNonNull(registeredAt, "registeredAt");
        this.status = RegistrationStatus.ACTIVE;
        update(registrationNumber, fullName, email, phone);
    }

    /**
     * Changes the registration data (RF016). The CA, date and status are not edited here. The
     * e-mail is kept as typed, without the surrounding spaces; its uniqueness ignores case (RN027).
     */
    public void update(String registrationNumber, String fullName, String email, String phone) {
        this.registrationNumber = Objects.requireNonNull(registrationNumber, "registrationNumber").strip();
        this.fullName = Objects.requireNonNull(fullName, "fullName").strip();
        this.email = Objects.requireNonNull(email, "email").strip();
        this.phone = Objects.requireNonNull(phone, "phone").strip();
    }

    /** Whether the given e-mail differs from the current one, so the login must be updated (D15). */
    public boolean isEmailChangedTo(String newEmail) {
        return !email.equals(newEmail.strip());
    }

    /**
     * Logical deactivation with the reason, the date and the administrator in the history (RF017,
     * RN009, D07). The account is blocked by the saga of the orchestrator (ORQ-04, RN028).
     */
    public ProfessorStatusHistory deactivate(String reason, UUID administratorAccountId, Instant changedAt) {
        if (!isActive()) {
            throw new BusinessRuleException("O docente já está inativo.");
        }
        return record(RegistrationStatus.INACTIVE, reason, administratorAccountId, changedAt);
    }

    /**
     * Compensation of the deactivation when the account could not be blocked (saga ORQ-04, EST-05, D55).
     * The history only grows, like the audit log: a new ACTIVE entry says why, the INACTIVE one stays.
     */
    public ProfessorStatusHistory reactivate(String reason, UUID administratorAccountId, Instant changedAt) {
        if (isActive()) {
            throw new BusinessRuleException("O docente já está ativo.");
        }
        return record(RegistrationStatus.ACTIVE, reason, administratorAccountId, changedAt);
    }

    /**
     * Compensation of an edition whose new e-mail the account refused (saga ORQ-03, EST-05): the professor
     * gets back the e-mail it had, which is still the login of the account.
     */
    public void restoreEmail(String previousEmail) {
        this.email = Objects.requireNonNull(previousEmail, "previousEmail").strip();
    }

    /**
     * Compensation of a registration whose account was not created (saga ORQ-02, EST-05): only a professor
     * that is still as it was registered may be removed, never one with a history of status.
     */
    public void requireRemovableAfterFailedRegistration() {
        if (!isActive() || !statusHistory.isEmpty()) {
            throw new BusinessRuleException("O docente já tem histórico de situação e não pode ser removido.");
        }
    }

    /** Validates the reason first: a refused change leaves the status as it was. */
    private ProfessorStatusHistory record(RegistrationStatus newStatus, String reason, UUID administratorAccountId,
                                          Instant changedAt) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("reason", "Informe o motivo da inativação.");
        }
        if (reason.strip().length() > REASON_MAX_LENGTH) {
            throw new BusinessRuleException("reason",
                    "O motivo deve ter no máximo " + REASON_MAX_LENGTH + " caracteres.");
        }
        this.status = newStatus;
        ProfessorStatusHistory entry = new ProfessorStatusHistory(newStatus, reason.strip(), changedAt,
                administratorAccountId);
        statusHistory.add(0, entry);
        return entry;
    }

    public boolean isActive() {
        return status == RegistrationStatus.ACTIVE;
    }

    public UUID getId() {
        return id;
    }

    public String getRegistrationNumber() {
        return registrationNumber;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public AcademicCenter getCenter() {
        return center;
    }

    public LocalDate getRegisteredAt() {
        return registeredAt;
    }

    public RegistrationStatus getStatus() {
        return status;
    }

    /** Status history, most recent first (RF018). Read-only: use {@link #deactivate}. */
    public List<ProfessorStatusHistory> getStatusHistory() {
        return Collections.unmodifiableList(statusHistory);
    }
}
