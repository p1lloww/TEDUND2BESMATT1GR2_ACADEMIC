package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Professor with its CA and status history (RF015 to RF018).
 *
 * <p>E-mail and phone are personal data (LGPD, RNF017): this response goes only to the
 * administrator. Other modules see the professor through {@code AcademicApi}, without them.
 *
 * @param accountId access account of the professor (D15), for the account routes of the
 *     administrator: profiles and password link (RF019, D25, EST-11); {@code null} only if the
 *     account is missing
 * @param statusHistory every change of status, most recent first (RF018)
 */
public record ProfessorResponse(
        UUID id,
        UUID accountId,
        UUID centerId,
        String centerName,
        String registrationNumber,
        String fullName,
        String email,
        String phone,
        LocalDate registeredAt,
        RegistrationStatus status,
        List<ProfessorStatusResponse> statusHistory) {
}
