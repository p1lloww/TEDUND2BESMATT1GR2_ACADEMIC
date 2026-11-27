package br.edu.ucsal.as.scea.academic.api;

import java.util.UUID;

/**
 * What the other modules may know about the active professor of an account (D16): no entity leaves
 * the Academic Structure module.
 *
 * <p>Requests uses it to fill the requester of a request (RF039) and to restrict the user to the
 * spaces of their own IES (RN030, D26).
 *
 * @param professorId id of the professor (the requester of the request)
 * @param fullName name of the professor, shown as the name of the requester (RF039)
 * @param centerId CA of the professor (D30: fixed after registration)
 * @param centerName name of the CA, shown with the request
 * @param institutionId IES of the CA (D27: fixed after registration)
 */
public record ProfessorSummary(UUID professorId, String fullName, UUID centerId, String centerName,
                               UUID institutionId) {
}
