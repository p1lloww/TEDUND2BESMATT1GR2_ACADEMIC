package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Shift offered by courses, such as "Matutino" (RF012, DOC-01).
 *
 * <p>A configurable list (Documento de Requisitos, Section 6, item 6): the initial values come from a
 * migration and the administrator can add or deactivate shifts. An inactive shift is not offered
 * to courses anymore, but the courses that already have it keep it (RN008).
 */
@Entity
@Table(name = "academic_shift")
public class Shift {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private RegistrationStatus status;

    /** For JPA only. */
    protected Shift() {
    }

    public Shift(String name) {
        this.name = name;
        this.status = RegistrationStatus.ACTIVE;
    }

    /** Logical deactivation (D07). */
    public void deactivate() {
        if (!isActive()) {
            throw new BusinessRuleException("O turno já está inativo.");
        }
        this.status = RegistrationStatus.INACTIVE;
    }

    public boolean isActive() {
        return status == RegistrationStatus.ACTIVE;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public RegistrationStatus getStatus() {
        return status;
    }
}
