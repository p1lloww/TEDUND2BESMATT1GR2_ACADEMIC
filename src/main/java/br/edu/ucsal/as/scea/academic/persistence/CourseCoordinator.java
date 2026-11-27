package br.edu.ucsal.as.scea.academic.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Coordinator of a course, part of a {@link Course} (RF012, D19, DOC-01).
 *
 * <p>The table keeps the history: the current coordinator is the one without {@code endedAt}.
 * Created only by {@link Course#assignCoordinator}.
 */
@Entity
@Table(name = "academic_course_coordinator")
public class CourseCoordinator {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "professor_id", nullable = false, updatable = false)
    private Professor professor;

    @Column(name = "started_at", nullable = false)
    private LocalDate startedAt;

    @Column(name = "ended_at")
    private LocalDate endedAt;

    /** For JPA only. */
    protected CourseCoordinator() {
    }

    CourseCoordinator(Professor professor, LocalDate startedAt) {
        this.professor = professor;
        this.startedAt = startedAt;
    }

    /** Ends the term; the coordinator stays only in the history (D19). */
    public void end(LocalDate endedAt) {
        this.endedAt = endedAt;
    }

    public boolean isCurrent() {
        return endedAt == null;
    }

    public UUID getId() {
        return id;
    }

    public Professor getProfessor() {
        return professor;
    }

    public LocalDate getStartedAt() {
        return startedAt;
    }

    public LocalDate getEndedAt() {
        return endedAt;
    }
}
