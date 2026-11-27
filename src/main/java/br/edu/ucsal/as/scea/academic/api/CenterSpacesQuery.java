package br.edu.ucsal.as.scea.academic.api;

import java.util.UUID;

/**
 * Port defined by Academic Structure and implemented by the Spaces module (D28, dependency
 * inversion as in D18): this way academic does not depend on spaces.
 */
public interface CenterSpacesQuery {

    /** Whether the Academic Center still has an active space, which blocks its deactivation (D28). */
    boolean hasActiveSpaces(UUID centerId);
}
