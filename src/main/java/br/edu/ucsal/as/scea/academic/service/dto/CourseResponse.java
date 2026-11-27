package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Course with its CA, shifts, current coordinator and coordinator history (RF012 to RF014).
 *
 * @param shifts shifts offered, ordered by name
 * @param currentCoordinator {@code null} while no coordinator was appointed (D19)
 * @param coordinatorHistory every term, most recent first, including the current one
 */
public record CourseResponse(
        UUID id,
        UUID centerId,
        String centerName,
        String acronym,
        String description,
        LocalDate registeredAt,
        RegistrationStatus status,
        List<ShiftResponse> shifts,
        CoordinatorResponse currentCoordinator,
        List<CoordinatorResponse> coordinatorHistory) {
}
