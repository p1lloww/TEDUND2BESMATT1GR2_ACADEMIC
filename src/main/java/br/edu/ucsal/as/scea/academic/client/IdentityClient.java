package br.edu.ucsal.as.scea.academic.client;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

/** The internal reads of the accounts in the identity-service (IDA-04, {@code InternalAccountController}). */
@HttpExchange("/internal/accounts")
interface IdentityClient {

    @GetExchange("/{accountId}/professor")
    ProfessorOfAccount professor(@PathVariable UUID accountId);

    @GetExchange("/{accountId}/login-email")
    LoginEmail loginEmail(@PathVariable UUID accountId);

    /** A query with a body: a page of professors sends up to 100 ids. */
    @PostExchange("/by-professors")
    AccountIds accountIds(@RequestBody ProfessorIds professors);

    /** {@code null} when the account does not exist or has no professor. */
    record ProfessorOfAccount(UUID professorId) {
    }

    /** {@code null} when the account does not exist. */
    record LoginEmail(String email) {
    }

    record ProfessorIds(Collection<UUID> professorIds) {
    }

    record AccountIds(Map<UUID, UUID> accountIds) {
    }
}
