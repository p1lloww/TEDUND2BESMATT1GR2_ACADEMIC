package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import br.edu.ucsal.as.scea.shared.exception.ConflictException;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Higher education institution, IES (RF004 to RF008, DOC-01).
 *
 * <p>Composes its rectors and pro-rectorates: they only exist inside the IES and are changed
 * through its methods. Following D24, the rules that depend only on these data are here; the
 * ones that need other records (unique acronym) or other modules stay in the service.
 * There is no delete: the IES is deactivated (D07, RN007).
 */
@Entity
@Table(name = "academic_institution")
public class Institution {

    /**
     * Current rector first, then the most recent. The start date alone does not decide: a rector
     * appointed and replaced on the same day ties with the successor, and the database returns ties
     * in any order.
     */
    private static final Comparator<Rector> RECTOR_HISTORY = Comparator
            .comparing(Rector::getEndedAt, Comparator.nullsFirst(Comparator.<LocalDate>reverseOrder()))
            .thenComparing(Rector::getStartedAt, Comparator.reverseOrder());

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "acronym", nullable = false, length = 20)
    private String acronym;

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
    @JoinColumn(name = "institution_id", nullable = false, updatable = false)
    @BatchSize(size = 50)
    private List<Rector> rectors = new ArrayList<>();

    @OneToMany(cascade = CascadeType.ALL)
    @JoinColumn(name = "institution_id", nullable = false, updatable = false)
    @OrderBy("name ASC")
    @BatchSize(size = 50)
    private List<ProRectorate> proRectorates = new ArrayList<>();

    /** For JPA only. */
    protected Institution() {
    }

    /** New IES: active and registered on the given date (RF004). */
    public Institution(String acronym, String name, String centralEmail, String centralPhone, LocalDate registeredAt) {
        update(acronym, name, centralEmail, centralPhone);
        this.registeredAt = registeredAt;
        this.status = RegistrationStatus.ACTIVE;
    }

    /** Changes the registration data (RF007). Registration date and status are not edited here. */
    public void update(String acronym, String name, String centralEmail, String centralPhone) {
        this.acronym = acronym;
        this.name = name;
        this.centralEmail = centralEmail;
        this.centralPhone = centralPhone;
    }

    /** Logical deactivation (RF008, D07). */
    public void deactivate() {
        if (!isActive()) {
            throw new BusinessRuleException("A IES já está inativa.");
        }
        this.status = RegistrationStatus.INACTIVE;
    }

    public boolean isActive() {
        return status == RegistrationStatus.ACTIVE;
    }

    /** RN008: an inactive IES does not receive new links (rector, pro-rectorates, pro-rectors). */
    public void requireActiveForNewLinks() {
        if (!isActive()) {
            throw new BusinessRuleException("A IES está inativa e não pode receber novos vínculos.");
        }
    }

    // ---------------------------------------------------------------- rector (RF005, RN001)

    /** Checks the rules of a new rector: active IES (RN008) and not the current rector again. */
    public void checkCanAppointRector(String rectorName) {
        requireActiveForNewLinks();
        currentRector()
                .filter(current -> current.getName().equalsIgnoreCase(rectorName))
                .ifPresent(current -> {
                    throw new BusinessRuleException("name", "Esta pessoa já é o reitor vigente.");
                });
    }

    /** Ends the current rector, if any; it stays only in the history (RN001). */
    public void endCurrentRector(LocalDate endedAt) {
        currentRector().ifPresent(current -> current.end(endedAt));
    }

    /** Appoints a new rector; the current one, if any, is ended on the same date (RN001). */
    public Rector appointRector(String rectorName, LocalDate startedAt) {
        checkCanAppointRector(rectorName);
        endCurrentRector(startedAt);
        Rector rector = new Rector(rectorName, startedAt);
        rectors.add(0, rector);
        return rector;
    }

    public Optional<Rector> currentRector() {
        return rectors.stream().filter(Rector::isCurrent).findFirst();
    }

    // ---------------------------------------------------------------- pro-rectorates (RF006, RN002)

    /** Creates a pro-rectorate with its pro-rector (RF006, D04). The name is unique in the IES. */
    public ProRectorate addProRectorate(String proRectorateName, String proRectorName, LocalDate startedAt) {
        requireActiveForNewLinks();
        checkProRectorateNameIsFree(proRectorateName, null);
        ProRectorate proRectorate = new ProRectorate(proRectorateName);
        proRectorate.appointProRector(proRectorName, startedAt);
        proRectorates.add(proRectorate);
        return proRectorate;
    }

    /** Renames a pro-rectorate of this IES (RF007). */
    public ProRectorate renameProRectorate(UUID proRectorateId, String newName) {
        ProRectorate proRectorate = proRectorate(proRectorateId);
        checkProRectorateNameIsFree(newName, proRectorate);
        proRectorate.rename(newName);
        return proRectorate;
    }

    /** Finds a pro-rectorate of this IES. */
    public ProRectorate proRectorate(UUID proRectorateId) {
        return proRectorates.stream()
                .filter(proRectorate -> Objects.equals(proRectorate.getId(), proRectorateId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Pró-reitoria não encontrada nesta IES."));
    }

    private void checkProRectorateNameIsFree(String proRectorateName, ProRectorate ignored) {
        boolean taken = proRectorates.stream()
                .filter(proRectorate -> proRectorate != ignored)
                .anyMatch(proRectorate -> proRectorate.getName().equalsIgnoreCase(proRectorateName));
        if (taken) {
            throw new ConflictException("name", "Já existe uma pró-reitoria com este nome nesta IES.");
        }
    }

    // ---------------------------------------------------------------- getters

    public UUID getId() {
        return id;
    }

    public String getAcronym() {
        return acronym;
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

    /** Rector history, current first, then the most recent. Read-only: use {@link #appointRector}. */
    public List<Rector> getRectors() {
        return rectors.stream().sorted(RECTOR_HISTORY).toList();
    }

    /** Pro-rectorates ordered by name. Read-only: use {@link #addProRectorate}. */
    public List<ProRectorate> getProRectorates() {
        return Collections.unmodifiableList(proRectorates);
    }
}
