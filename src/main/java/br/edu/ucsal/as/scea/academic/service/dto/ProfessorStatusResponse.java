package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * A change of status of a professor (RF018).
 *
 * @param changedByAccountId account of the administrator responsible (D16: only the id)
 */
public record ProfessorStatusResponse(
        UUID id,
        RegistrationStatus status,
        String reason,
        Instant changedAt,
        UUID changedByAccountId) {
}
