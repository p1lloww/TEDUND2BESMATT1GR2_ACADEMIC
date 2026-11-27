/**
 * The clients of the other services that the academic-service reads from (EST-04, D47): the
 * {@link br.edu.ucsal.as.scea.identity.api.AccountsApi} over the internal routes of the identity-service (IDA-04)
 * and the {@link br.edu.ucsal.as.scea.academic.api.CenterSpacesQuery} over the spaces-service (ESP-03), with
 * {@code @HttpExchange}, the Eureka (load balancer) and the token of the request forwarded (D54).
 *
 * <p>A service that cannot answer is a 503 with its name: the operation is refused instead of decided on a guess.
 */
package br.edu.ucsal.as.scea.academic.client;
