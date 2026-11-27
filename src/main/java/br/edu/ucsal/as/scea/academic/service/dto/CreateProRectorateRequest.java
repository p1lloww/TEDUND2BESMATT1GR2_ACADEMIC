package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** New pro-rectorate with its pro-rector (RF006, D04: name and appointed pro-rector). */
public record CreateProRectorateRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 150) String proRectorName) {
}
