package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** New registration data of an IES (RF007). The rector and pro-rectorates have their own endpoints. */
public record UpdateInstitutionRequest(
        @NotBlank @Size(max = 20) String acronym,
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Email @Size(max = 254) String centralEmail,
        @NotBlank @Pattern(regexp = "\\d{10,11}", message = "Informe DDD e número, só dígitos (10 ou 11).")
        String centralPhone) {
}
