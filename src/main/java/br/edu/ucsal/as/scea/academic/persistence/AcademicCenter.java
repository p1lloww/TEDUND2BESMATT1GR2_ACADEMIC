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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Academic Center, CA (= "Escola", D05), linked to one IES (RF009 to RF011, RN003, DOC-01).
 *
 * <p>Composes its coordinators: the coordinator is optional on registration and appointed once
 * the professor exists, with at most one current (RN004, D19). Following D24, the rules that
 * depend only on the CA and on the data passed to its methods are here; the ones that need other
 * records (unique name in the IES, active IES) stay in the service. There is no delete (D07).
 */
@Entity
@Table(name = "academic_center")
public class AcademicCenter {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Required: every CA belongs to exactly one IES (RN003), set on registration only (D27). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "institution_id", nullable = false, updatable = false)
    private Institution institution;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "central_email", nullable = false, length = 254)
    private String centralEmail;

    @Column(name = "central_phone", nullable = false, length = 20)
    private String centralPhone;

    @Column(name = "registered_at", nullable = false)
    private LocalDate registeredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private RegistrationStatus status;

    @OneToMany(cascade = CascadeType.ALL)
    @JoinColumn(name = "center_id", nullable = false, updatable = false)
    @OrderBy("startedAt DESC")
    @BatchSize(size = 50)
    private List<CenterCoordinator> coordinators = new ArrayList<>();

    /** For JPA only. */
    protected AcademicCenter() {
    }

    /** New CA: active and registered on the given date (RF009). The IES is fixed from here on (D27). */
    public AcademicCenter(Institution institution, String name, String centralEmail, String centralPhone,
                          LocalDate registeredAt) {
        this.institution = Objects.requireNonNull(institution, "institution");
        update(name, centralEmail, centralPhone);
        this.registeredAt = registeredAt;
        this.status = RegistrationStatus.ACTIVE;
    }

    /**
     * Changes the registration data (RF010). The IES is not edited: professors and spaces reach it
     * through the CA, so changing it would move all of them to another IES (D27). Date and status
     * are not edited here either.
     */
    public void update(String name, String centralEmail, String centralPhone) {
        this.name = name;
        this.centralEmail = centralEmail;
        this.centralPhone = centralPhone;
    }

    /** Logical deactivation (RF011, D07). The coordinator history is kept. */
    public void deactivate() {
        if (!isActive()) {
            throw new BusinessRuleException("O CA já está inativo.");
        }
        this.status = RegistrationStatus.INACTIVE;
    }

    public boolean isActive() {
        return status == RegistrationStatus.ACTIVE;
    }

    /** RN008: an inactive CA does not receive new links (coordinator, courses, professors, spaces). */
    public void requireActiveForNewLinks() {
        if (!isActive()) {
            throw new BusinessRuleException("O CA está inativo e não pode receber novos vínculos.");
        }
    }

    // ---------------------------------------------------------------- coordinator (RN004, D19)

    /**
     * Checks the rules of a new coordinator: active CA (RN008), active professor of this same CA,
     * and not the current coordinator again.
     */
    public void checkCanAssignCoordinator(Professor professor) {
        requireActiveForNewLinks();
        if (!professor.isActive()) {
            throw new BusinessRuleException("professorId", "O docente está inativo e não pode ser coordenador.");
        }
        if (!isSameCenter(professor.getCenter())) {
            throw new BusinessRuleException("professorId", "O coordenador deve ser um docente deste CA.");
        }
        currentCoordinator()
                .filter(current -> isSameProfessor(current.getProfessor(), professor))
                .ifPresent(current -> {
                    throw new BusinessRuleException("professorId", "Este docente já é o coordenador vigente.");
                });
    }

    /** Ends the current coordinator, if any; it stays only in the history (RN004). */
    public void endCurrentCoordinator(LocalDate endedAt) {
        currentCoordinator().ifPresent(current -> current.end(endedAt));
    }

    /** Appoints the coordinator; the current one, if any, is ended on the same date (RN004, D19). */
    public CenterCoordinator assignCoordinator(Professor professor, LocalDate startedAt) {
        checkCanAssignCoordinator(professor);
        endCurrentCoordinator(startedAt);
        CenterCoordinator coordinator = new CenterCoordinator(professor, startedAt);
        coordinators.add(0, coordinator);
        return coordinator;
    }

    public Optional<CenterCoordinator> currentCoordinator() {
        return coordinators.stream().filter(CenterCoordinator::isCurrent).findFirst();
    }

    /**
     * Compares by id when there is one: the professor's CA may be a Hibernate proxy, a different
     * object that represents this same CA.
     */
    private boolean isSameCenter(AcademicCenter other) {
        return other == this || (other != null && id != null && id.equals(other.getId()));
    }

    private static boolean isSameProfessor(Professor a, Professor b) {
        return a == b || (a.getId() != null && a.getId().equals(b.getId()));
    }

    // ---------------------------------------------------------------- getters

    public UUID getId() {
        return id;
    }

    public Institution getInstitution() {
        return institution;
    }

    public String getName() {
        return name;
    }

    public String getCentralEmail() {
        return centralEmail;
    }

    public String getCentralPhone() {
        return centralPhone;
    }

    public LocalDate getRegisteredAt() {
        return registeredAt;
    }

    public RegistrationStatus getStatus() {
        return status;
    }

    /** Coordinator history, most recent first. Read-only: use {@link #assignCoordinator}. */
    public List<CenterCoordinator> getCoordinators() {
        return Collections.unmodifiableList(coordinators);
    }
}
