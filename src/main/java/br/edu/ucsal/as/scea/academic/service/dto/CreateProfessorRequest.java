package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Data to register a professor (RF015). The date is today and the status is active; the access
 * account is created with the registration (D15, D25).
 *
 * @param centerId CA of the professor, required and active (RN006, RN008); not editable afterwards (D30)
 * @param registrationNumber registration number (matrícula), unique
 * @param email contact e-mail and login of the account, unique ignoring case (RN027)
 * @param phone digits only, with area code (10 or 11 digits); the front formats it (RNF005)
 */
public record CreateProfessorRequest(
        @NotNull UUID centerId,
        @NotBlank @Size(max = 30) String registrationNumber,
        @NotBlank @Size(max = 150) String fullName,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Pattern(regexp = "\\d{10,11}", message = "Informe DDD e número, só dígitos (10 ou 11).")
        String phone) {
}
