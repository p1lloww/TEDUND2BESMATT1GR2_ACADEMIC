package br.edu.ucsal.as.scea.academic.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Appointment of a rector, part of an {@link Institution} (RF005, RN001, DOC-01).
 *
 * <p>The table keeps the rector history: the current rector is the one without {@code endedAt}.
 * Created only by {@link Institution#appointRector}.
 */
@Entity
@Table(name = "academic_rector")
public class Rector {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "started_at", nullable = false)
    private LocalDate startedAt;

    @Column(name = "ended_at")
    private LocalDate endedAt;

    /** For JPA only. */
    protected Rector() {
    }

    Rector(String name, LocalDate startedAt) {
        this.name = name;
        this.startedAt = startedAt;
    }

    /** Ends the appointment; the rector stays only in the history (RN001). */
    public void end(LocalDate endedAt) {
        this.endedAt = endedAt;
    }

    public boolean isCurrent() {
        return endedAt == null;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public LocalDate getStartedAt() {
        return startedAt;
    }

    public LocalDate getEndedAt() {
        return endedAt;
    }
}
