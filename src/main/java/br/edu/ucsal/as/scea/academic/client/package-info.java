/**
 * Implementations of the ports that, in the monolith, other modules implemented in the same process:
 * {@link br.edu.ucsal.as.scea.identity.api.AccountsApi} (identity-service) and
 * {@link br.edu.ucsal.as.scea.academic.api.CenterSpacesQuery} (spaces-service).
 *
 * <p>Until the HTTP clients of the EST-04, the {@code Pending*} classes stand in for them: anything that
 * would change or depend on the answer of the other service is refused with 503, so no operation is
 * left half done nor decided on a guess (D52).
 */
package br.edu.ucsal.as.scea.academic.client;
