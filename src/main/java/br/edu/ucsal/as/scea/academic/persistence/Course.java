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
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Course of an Academic Center (RF012 to RF014, RN005, DOC-01).
 *
 * <p>Belongs to one CA, fixed after registration, and offers one or more shifts from the
 * configurable list. Composes its coordinators: optional on registration and appointed once the
 * professor exists, with at most one current (D19). Following D24, the rules that depend only on
 * the course and on the data passed to its methods are here; the ones that need other records
 * (active CA, unique acronym in the CA) stay in the service. There is no delete (D07).
 */
@Entity
@Table(name = "academic_course")
public class Course {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Required: every course belongs to exactly one CA (RN005). Not editable after registration. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "center_id", nullable = false, updatable = false)
    private AcademicCenter center;

    @Column(name = "acronym", nullable = false, length = 20)
    private String acronym;

    @Column(name = "description", nullable = false, length = 200)
    private String description;

    @Column(name = "registered_at", nullable = false)
    private LocalDate registeredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private RegistrationStatus status;

    @ManyToMany
    @JoinTable(name = "academic_course_shift",
            joinColumns = @JoinColumn(name = "course_id"),
            inverseJoinColumns = @JoinColumn(name = "shift_id"))
    @BatchSize(size = 50)
    private Set<Shift> shifts = new HashSet<>();

    @OneToMany(cascade = CascadeType.ALL)
    @JoinColumn(name = "course_id", nullable = false, updatable = false)
    @OrderBy("startedAt DESC")
    @BatchSize(size = 50)
    private List<CourseCoordinator> coordinators = new ArrayList<>();

    /** For JPA only. */
    protected Course() {
    }

    /** New course: active and registered on the given date, with at least one active shift (RF012). */
    public Course(AcademicCenter center, String acronym, String description, Collection<Shift> shifts,
                  LocalDate registeredAt) {
        this.center = Objects.requireNonNull(center, "center");
        this.status = RegistrationStatus.ACTIVE;
        update(acronym, description, shifts);
        this.registeredAt = registeredAt;
    }

    /**
     * Changes the registration data and the shifts (RF013). The CA, date and status are not edited
     * here. A shift that the course already offers stays even if it was deactivated later; a shift
     * being added must be active, and an inactive course does not receive new shifts (RN008).
     */
    public void update(String acronym, String description, Collection<Shift> newShifts) {
        if (newShifts == null || newShifts.isEmpty()) {
            throw new BusinessRuleException("shiftIds", "Informe ao menos um turno.");
        }
        for (Shift shift : newShifts) {
            if (offers(shift)) {
                continue;
            }
            if (!isActive()) {
                throw new BusinessRuleException("shiftIds",
                        "O curso está inativo e não pode receber novos vínculos.");
            }
            if (!shift.isActive()) {
                throw new BusinessRuleException("shiftIds",
                        "O turno " + shift.getName() + " está inativo e não pode ser vinculado ao curso.");
            }
        }
        this.acronym = acronym;
        this.description = description;
        this.shifts.clear();
        this.shifts.addAll(newShifts);
    }

    /** Logical deactivation (RF014, D07). The coordinator history is kept. */
    public void deactivate() {
        if (!isActive()) {
            throw new BusinessRuleException("O curso já está inativo.");
        }
        this.status = RegistrationStatus.INACTIVE;
    }

    public boolean isActive() {
        return status == RegistrationStatus.ACTIVE;
    }

    // ---------------------------------------------------------------- coordinator (D19)

    /**
     * Checks the rules of a new coordinator: active course (RN008), active professor of the same CA
     * as the course, and not the current coordinator again.
     */
    public void checkCanAssignCoordinator(Professor professor) {
        if (!isActive()) {
            throw new BusinessRuleException("O curso está inativo e não pode receber novos vínculos.");
        }
        if (!professor.isActive()) {
            throw new BusinessRuleException("professorId", "O docente está inativo e não pode ser coordenador.");
        }
        if (professor.getCenter() != center && !sameId(professor.getCenter().getId(), center.getId())) {
            throw new BusinessRuleException("professorId", "O coordenador deve ser um docente do CA do curso.");
        }
        currentCoordinator()
                .filter(current -> current.getProfessor() == professor
                        || sameId(current.getProfessor().getId(), professor.getId()))
                .ifPresent(current -> {
                    throw new BusinessRuleException("professorId", "Este docente já é o coordenador vigente.");
                });
    }

    /** Ends the current coordinator, if any; it stays only in the history (D19). */
    public void endCurrentCoordinator(LocalDate endedAt) {
        currentCoordinator().ifPresent(current -> current.end(endedAt));
    }

    /** Appoints the coordinator; the current one, if any, is ended on the same date (D19). */
    public CourseCoordinator assignCoordinator(Professor professor, LocalDate startedAt) {
        checkCanAssignCoordinator(professor);
        endCurrentCoordinator(startedAt);
        CourseCoordinator coordinator = new CourseCoordinator(professor, startedAt);
        coordinators.add(0, coordinator);
        return coordinator;
    }

    public Optional<CourseCoordinator> currentCoordinator() {
        return coordinators.stream().filter(CourseCoordinator::isCurrent).findFirst();
    }

    private boolean offers(Shift shift) {
        return shifts.stream().anyMatch(offered -> offered == shift || sameId(offered.getId(), shift.getId()));
    }

    /**
     * Compares by id when there is one: Hibernate may give an associated entity as a proxy, a
     * different object that represents the same record.
     */
    private static boolean sameId(UUID a, UUID b) {
        return a != null && a.equals(b);
    }

    // ---------------------------------------------------------------- getters

    public UUID getId() {
        return id;
    }

    public AcademicCenter getCenter() {
        return center;
    }

    public String getAcronym() {
        return acronym;
    }

    public String getDescription() {
        return description;
    }

    public LocalDate getRegisteredAt() {
        return registeredAt;
    }

    public RegistrationStatus getStatus() {
        return status;
    }

    /** Shifts offered by the course. Read-only: use {@link #update}. */
    public Set<Shift> getShifts() {
        return Collections.unmodifiableSet(shifts);
    }

    /** Coordinator history, most recent first. Read-only: use {@link #assignCoordinator}. */
    public List<CourseCoordinator> getCoordinators() {
        return Collections.unmodifiableList(coordinators);
    }
}
