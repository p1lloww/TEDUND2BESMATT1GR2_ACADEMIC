package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * IES with rector, rector history and pro-rectorates (RF004 to RF007).
 *
 * @param currentRector {@code null} when no rector was appointed yet
 * @param rectorHistory every appointment, most recent first, including the current one (RN001)
 */
public record InstitutionDetailsResponse(
        UUID id,
        String acronym,
        String name,
        String centralEmail,
        String centralPhone,
        LocalDate registeredAt,
        RegistrationStatus status,
        AppointmentResponse currentRector,
        List<AppointmentResponse> rectorHistory,
        List<ProRectorateResponse> proRectorates) {
}
