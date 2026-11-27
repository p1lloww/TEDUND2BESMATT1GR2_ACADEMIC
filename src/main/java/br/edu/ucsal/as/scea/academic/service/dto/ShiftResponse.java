package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;

import java.util.UUID;

/** A shift of the configurable list (RF012). */
public record ShiftResponse(UUID id, String name, RegistrationStatus status) {
}
