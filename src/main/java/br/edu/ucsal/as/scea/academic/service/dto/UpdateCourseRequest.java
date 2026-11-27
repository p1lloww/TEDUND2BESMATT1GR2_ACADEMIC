package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/**
 * New data of a course, including its shifts (RF013). The CA is not editable: the field is not
 * accepted (400, unknown field). The coordinator has its own endpoint.
 */
public record UpdateCourseRequest(
        @NotBlank @Size(max = 20) String acronym,
        @NotBlank @Size(max = 200) String description,
        @NotEmpty Set<@NotNull UUID> shiftIds) {
}
