package br.edu.ucsal.as.scea.academic.service.dto;

import java.util.UUID;

/** IES of an Academic Center (EST-03, RN030, D26); {@code institutionId} is null when the CA does not exist. */
public record CenterInstitutionResponse(UUID institutionId) {
}
