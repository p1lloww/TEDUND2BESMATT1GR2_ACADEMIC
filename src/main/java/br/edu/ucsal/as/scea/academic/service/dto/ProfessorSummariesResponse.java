package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.api.ProfessorSummary;
import java.util.Map;
import java.util.UUID;

/** Professor id → summary, active or not (EST-03); an unknown id is left out. */
public record ProfessorSummariesResponse(Map<UUID, ProfessorSummary> professors) {
}
