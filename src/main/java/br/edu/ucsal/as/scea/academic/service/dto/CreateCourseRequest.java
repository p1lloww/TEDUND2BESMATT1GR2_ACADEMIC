package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/**
 * Data to register a course (RF012). The coordinator is appointed later, once the professor
 * exists (D19).
 *
 * @param centerId CA of the course, required and active (RN005, RN008); not editable afterwards
 * @param shiftIds shifts offered, from the configurable list ({@code GET /shifts}); at least one
 */
public record CreateCourseRequest(
        @NotNull UUID centerId,
        @NotBlank @Size(max = 20) String acronym,
        @NotBlank @Size(max = 200) String description,
        @NotEmpty Set<@NotNull UUID> shiftIds) {
}
