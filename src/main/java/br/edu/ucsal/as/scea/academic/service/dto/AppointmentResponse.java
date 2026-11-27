package br.edu.ucsal.as.scea.academic.service.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * An appointment of a rector or pro-rector.
 *
 * @param endedAt {@code null} for the current one
 */
public record AppointmentResponse(UUID id, String name, LocalDate startedAt, LocalDate endedAt) {
}
