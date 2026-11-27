package br.edu.ucsal.as.scea.academic.service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Reason of the deactivation of a professor, such as leave, dismissal or contract suspension (RF017,
 * RN009). Goes to the status history.
 */
public record DeactivateProfessorRequest(@NotBlank @Size(max = 500) String reason) {
}
