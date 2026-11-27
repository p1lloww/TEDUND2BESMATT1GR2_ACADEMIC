package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** Professor appointed as coordinator (RN004, D19). Must be an active professor of the same CA. */
public record AssignCoordinatorRequest(@NotNull UUID professorId) {
}
