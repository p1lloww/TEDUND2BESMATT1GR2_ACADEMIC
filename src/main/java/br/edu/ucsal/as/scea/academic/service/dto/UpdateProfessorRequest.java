package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * New registration data of a professor (RF016). The CA is set on registration and is not edited
 * (D30): sending {@code centerId} is refused as an unknown field. Changing the e-mail also changes
 * the login of the account (RN027, D15).
 *
 * @param phone digits only, with area code (10 or 11 digits); the front formats it (RNF005)
 */
public record UpdateProfessorRequest(
        @NotBlank @Size(max = 30) String registrationNumber,
        @NotBlank @Size(max = 150) String fullName,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Pattern(regexp = "\\d{10,11}", message = "Informe DDD e número, só dígitos (10 ou 11).")
        String phone) {
}
