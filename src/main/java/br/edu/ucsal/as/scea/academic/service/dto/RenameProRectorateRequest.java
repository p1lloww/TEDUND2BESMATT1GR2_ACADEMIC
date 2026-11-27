package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** New name of a pro-rectorate (RF007). */
public record RenameProRectorateRequest(@NotBlank @Size(max = 150) String name) {
}
