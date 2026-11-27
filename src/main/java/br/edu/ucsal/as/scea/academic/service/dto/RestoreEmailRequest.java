package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The e-mail a professor had before an edition the account refused (compensation of the saga ORQ-03). */
public record RestoreEmailRequest(@NotBlank @Email @Size(max = 254) String email) {
}
