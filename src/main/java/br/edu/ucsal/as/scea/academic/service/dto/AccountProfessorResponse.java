package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.api.ProfessorSummary;

/**
 * Active professor of an account (EST-03, RN030, RF039); {@code professor} is null when the account has no
 * professor or the professor is inactive.
 */
public record AccountProfessorResponse(ProfessorSummary professor) {
}
