package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Data to register an Academic Center (RF009). The coordinator is appointed later, once the
 * professor exists (D19).
 *
 * @param institutionId IES of the CA, required and active (RN003, RN008)
 * @param centralPhone digits only, with area code (10 or 11 digits); the front formats it (RNF005)
 */
public record CreateAcademicCenterRequest(
        @NotNull UUID institutionId,
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Email @Size(max = 254) String centralEmail,
        @NotBlank @Pattern(regexp = "\\d{10,11}", message = "Informe DDD e número, só dígitos (10 ou 11).")
        String centralPhone) {
}
