package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.shared.persistence.TextSearch;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Professor filters of the listing (RF020, EST-05): each filter left empty is ignored, and the ones given
 * add up (AND). Criteria query: every value goes as a bound parameter (RNF015).
 */
public final class ProfessorSpecifications {

    private ProfessorSpecifications() {
    }

    public static Specification<Professor> filter(String name, String registrationNumber, UUID centerId, RegistrationStatus status) {
        return (root, query, builder) -> {
            List<Predicate> filters = new ArrayList<>();
            if (name != null) {
                filters.add(TextSearch.containsIgnoreCase(builder, root.<String>get("fullName"), name));
            }
            if (registrationNumber != null) {
                filters.add(TextSearch.containsIgnoreCase(builder, root.<String>get("registrationNumber"), registrationNumber));
            }
            if (centerId != null) {
                filters.add(builder.equal(root.get("center").get("id"), centerId));
            }
            if (status != null) {
                filters.add(builder.equal(root.get("status"), status));
            }
            return builder.and(filters.toArray(Predicate[]::new));
        };
    }
}
