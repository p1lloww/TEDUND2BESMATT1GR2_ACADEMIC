package br.edu.ucsal.as.scea.academic.service.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A coordinator term of a CA or course.
 *
 * @param endedAt {@code null} for the current one
 */
public record CoordinatorResponse(
        UUID id,
        UUID professorId,
        String professorName,
        LocalDate startedAt,
        LocalDate endedAt) {
}
