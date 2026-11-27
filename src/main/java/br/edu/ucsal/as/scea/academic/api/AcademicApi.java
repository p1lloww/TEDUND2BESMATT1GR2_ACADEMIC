package br.edu.ucsal.as.scea.academic.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Public API of the Academic Structure module for the other modules (D16, DOC-01).
 *
 * <p>Spaces and Requests use it to restrict the user to the spaces of their own IES (RN030, D26)
 * and the collaborator to the spaces of their own CA (RN015).
 */
public interface AcademicApi {

    /**
     * IES of an Academic Center (RN003, RN030, D26). The IES of a CA does not change (D27).
     *
     * @return empty when the CA does not exist
     */
    Optional<UUID> findCenterInstitutionId(UUID centerId);

    /**
     * Whether the Academic Center exists and is active (RN008, RN013). Spaces uses it before
     * linking a new space to a CA (ESP-01).
     */
    boolean isCenterActive(UUID centerId);

    /**
     * Academic Center of the active professor linked to an access account (RN006, D15). Spaces uses
     * it to find the CA of the logged-in collaborator (RN015) without depending on Identity (D16).
     *
     * @return empty when the account has no professor (e.g. the initial administrator) or the
     *     professor is inactive
     */
    Optional<UUID> findActiveAccountCenterId(UUID accountId);

    /**
     * Active professor linked to an access account, with the CA and the IES (RN006, D15). Requests
     * uses it to fill the requester (RF039) and to check the IES of the space (RN030, D26).
     *
     * @return empty when the account has no professor (e.g. the initial administrator) or the
     *     professor is inactive: such an account does not register requests (RN030)
     */
    Optional<ProfessorSummary> findActiveAccountProfessor(UUID accountId);

    /**
     * Several professors at once, active or not, with their CA and IES (SOL-04). Requests uses it to
     * show the name of the requester in its lists without one call per request (RF030, RF042).
     *
     * @return professor id → summary; an unknown id is left out
     */
    Map<UUID, ProfessorSummary> findProfessors(Collection<UUID> professorIds);
}
