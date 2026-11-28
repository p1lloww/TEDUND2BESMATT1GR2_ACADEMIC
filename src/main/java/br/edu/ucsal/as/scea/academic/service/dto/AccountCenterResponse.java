package br.edu.ucsal.as.scea.academic.service.dto;

import java.util.UUID;

/**
 * CA of the active professor of an account (EST-03, RN015); {@code centerId} is null when the account has no
 * professor or the professor is inactive.
 */
public record AccountCenterResponse(UUID centerId) {
}
