package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.shared.persistence.TextSearch;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Course filters of the listing (RF020, EST-05): each filter left empty is ignored, and the ones given
 * add up (AND). Criteria query: every value goes as a bound parameter (RNF015).
 */
public final class CourseSpecifications {

    private CourseSpecifications() {
    }

    public static Specification<Course> filter(String acronym, String description, UUID centerId, RegistrationStatus status) {
        return (root, query, builder) -> {
            List<Predicate> filters = new ArrayList<>();
            if (acronym != null) {
                filters.add(TextSearch.containsIgnoreCase(builder, root.<String>get("acronym"), acronym));
            }
            if (description != null) {
                filters.add(TextSearch.containsIgnoreCase(builder, root.<String>get("description"), description));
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
