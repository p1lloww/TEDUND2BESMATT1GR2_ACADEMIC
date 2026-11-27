package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Academic Center with its IES, current coordinator and coordinator history (RF009 to RF011).
 *
 * @param currentCoordinator {@code null} while no coordinator was appointed (D19)
 * @param coordinatorHistory every term, most recent first, including the current one (RN004)
 */
public record AcademicCenterResponse(
        UUID id,
        UUID institutionId,
        String institutionAcronym,
        String name,
        String centralEmail,
        String centralPhone,
        LocalDate registeredAt,
        RegistrationStatus status,
        CoordinatorResponse currentCoordinator,
        List<CoordinatorResponse> coordinatorHistory) {
}
