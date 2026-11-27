package br.edu.ucsal.as.scea.academic.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.UUID;

/**
 * Persistence of {@link Professor}. The status history is saved with the professor, so it has no
 * repository of its own. Queries always parameterized (RNF015).
 *
 * <p>The e-mail checks use an explicit {@code lower()}: the derived {@code IgnoreCase} generates
 * {@code upper(email) = upper(?)}, which cannot use the {@code lower(email)} unique index (RN027).
 */
public interface ProfessorRepository extends JpaRepository<Professor, UUID>, JpaSpecificationExecutor<Professor> {

    /** Active professors of a CA, which block its deactivation (D28). */
    long countByCenterIdAndStatus(UUID centerId, RegistrationStatus status);

    /** Whether the e-mail is already used by a professor, ignoring case (RN027). */
    @Query("select count(p) > 0 from Professor p where lower(p.email) = lower(:email)")
    boolean existsByEmailIgnoreCase(String email);

    /** Same as {@link #existsByEmailIgnoreCase}, ignoring the professor being edited. */
    @Query("select count(p) > 0 from Professor p where lower(p.email) = lower(:email) and p.id <> :id")
    boolean existsByEmailIgnoreCaseAndIdNot(String email, UUID id);

    boolean existsByRegistrationNumber(String registrationNumber);

    boolean existsByRegistrationNumberAndIdNot(String registrationNumber, UUID id);

    /** Whether the professor coordinates or coordinated a CA or a course, current or past (EST-05). */
    @Query("""
            select (select count(c) from CenterCoordinator c where c.professor.id = :professorId)
                 + (select count(k) from CourseCoordinator k where k.professor.id = :professorId) > 0
            from Professor p where p.id = :professorId""")
    boolean hasCoordination(UUID professorId);

    /** Page of the listing (EST-05): also loads the CA, which every response shows. */
    @Override
    @EntityGraph(attributePaths = "center")
    Page<Professor> findAll(Specification<Professor> spec, Pageable pageable);
}
