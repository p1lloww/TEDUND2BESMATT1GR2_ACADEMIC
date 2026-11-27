package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Name of the new pro-rector (RF006). */
public record AppointProRectorRequest(@NotBlank @Size(max = 150) String name) {
}
