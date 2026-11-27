package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Name of the new rector (RF005). */
public record AppointRectorRequest(@NotBlank @Size(max = 150) String name) {
}
