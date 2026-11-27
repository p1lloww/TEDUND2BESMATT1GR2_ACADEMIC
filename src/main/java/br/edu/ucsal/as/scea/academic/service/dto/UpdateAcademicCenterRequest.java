package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * New registration data of an Academic Center (RF010). The IES is set on registration and is not
 * edited (D27): sending {@code institutionId} is refused as an unknown field. The coordinator has
 * its own endpoint.
 *
 * @param centralPhone digits only, with area code (10 or 11 digits); the front formats it (RNF005)
 */
public record UpdateAcademicCenterRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Email @Size(max = 254) String centralEmail,
        @NotBlank @Pattern(regexp = "\\d{10,11}", message = "Informe DDD e número, só dígitos (10 ou 11).")
        String centralPhone) {
}
