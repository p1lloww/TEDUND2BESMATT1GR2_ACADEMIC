package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;

/** Requesters of a page of requests (EST-03, RF030, RF042): up to one page of the requests-service. */
public record ProfessorSummariesRequest(@NotNull @Size(max = 200) Set<@NotNull UUID> professorIds) {
}
