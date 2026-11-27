package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;

import java.util.List;
import java.util.UUID;

/**
 * Pro-rectorate with its current pro-rector and the appointment history (RF006, RN002).
 *
 * @param currentProRector {@code null} when there is none
 */
public record ProRectorateResponse(
        UUID id,
        String name,
        RegistrationStatus status,
        AppointmentResponse currentProRector,
        List<AppointmentResponse> proRectorHistory) {
}
