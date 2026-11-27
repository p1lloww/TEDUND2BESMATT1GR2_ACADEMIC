package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Data to register an IES (RF004). The rector is optional here and can be appointed later (RF005).
 *
 * @param centralPhone digits only, with area code (10 or 11 digits); the front formats it (RNF005)
 */
public record CreateInstitutionRequest(
        @NotBlank @Size(max = 20) String acronym,
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Email @Size(max = 254) String centralEmail,
        @NotBlank @Pattern(regexp = "\\d{10,11}", message = "Informe DDD e número, só dígitos (10 ou 11).")
        String centralPhone,
        @Size(max = 150) String rectorName) {
}
