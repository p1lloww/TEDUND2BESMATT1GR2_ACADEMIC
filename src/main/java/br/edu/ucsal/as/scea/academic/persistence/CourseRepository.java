package br.edu.ucsal.as.scea.academic.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.UUID;

/**
 * Persistence of {@link Course}. Coordinators are saved with it (composition, DOC-01).
 * Derived queries only: always parameterized (RNF015). The list queries also load the CA, which
 * every response shows.
 */
public interface CourseRepository extends JpaRepository<Course, UUID>, JpaSpecificationExecutor<Course> {

    /** The acronym is unique inside the CA (uq_academic_course_acronym). */
    boolean existsByCenterIdAndAcronymIgnoreCase(UUID centerId, String acronym);

    boolean existsByCenterIdAndAcronymIgnoreCaseAndIdNot(UUID centerId, String acronym, UUID id);

    /** Active courses of a CA, which block its deactivation (D28). */
    long countByCenterIdAndStatus(UUID centerId, RegistrationStatus status);

    /** Page of the listing (EST-05): also loads the CA, which every response shows. */
    @Override
    @EntityGraph(attributePaths = "center")
    Page<Course> findAll(Specification<Course> spec, Pageable pageable);
}
