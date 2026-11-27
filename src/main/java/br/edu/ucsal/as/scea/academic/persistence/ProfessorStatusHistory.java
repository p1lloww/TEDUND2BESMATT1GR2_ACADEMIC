package br.edu.ucsal.as.scea.academic.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Change of status of a {@link Professor}, with the reason, the date and the administrator (RF018,
 * RN009, DOC-01).
 *
 * <p>The administrator is only the id of an account of the Identity and Access module, without a
 * foreign key (D16). Created only by {@link Professor#deactivate}; never changed afterwards.
 */
@Entity
@Table(name = "academic_professor_status_history")
public class ProfessorStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10, updatable = false)
    private RegistrationStatus status;

    @Column(name = "reason", nullable = false, length = Professor.REASON_MAX_LENGTH, updatable = false)
    private String reason;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    @Column(name = "changed_by_account_id", nullable = false, updatable = false)
    private UUID changedByAccountId;

    /** For JPA only. */
    protected ProfessorStatusHistory() {
    }

    ProfessorStatusHistory(RegistrationStatus status, String reason, Instant changedAt, UUID changedByAccountId) {
        this.status = status;
        this.reason = reason;
        this.changedAt = changedAt;
        this.changedByAccountId = changedByAccountId;
    }

    public UUID getId() {
        return id;
    }

    public RegistrationStatus getStatus() {
        return status;
    }

    public String getReason() {
        return reason;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public UUID getChangedByAccountId() {
        return changedByAccountId;
    }
}
