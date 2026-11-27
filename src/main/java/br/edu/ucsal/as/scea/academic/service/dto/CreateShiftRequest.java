package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** New shift of the configurable list (RF012), such as "Integral". */
public record CreateShiftRequest(@NotBlank @Size(max = 50) String name) {
}
