package br.edu.ucsal.as.scea.academic.client;

import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@link AccountsApi} over HTTP (EST-04, D47): the methods the module always called, now answered by the
 * identity-service. The module does not change a line: only this implementation replaced the {@code Pending} one
 * of the EST-02 (D52).
 */
@Component
class HttpAccountsApi implements AccountsApi {

    private final IdentityClient identity;

    HttpAccountsApi(IdentityClient identity) {
        this.identity = identity;
    }

    @Override
    public Optional<UUID> findProfessorId(UUID accountId) {
        return Optional.ofNullable(identity.professor(accountId).professorId());
    }

    @Override
    public Optional<String> findLoginEmail(UUID accountId) {
        return Optional.ofNullable(identity.loginEmail(accountId).email());
    }

    /** No call for an empty page: nothing to ask. */
    @Override
    public Map<UUID, UUID> findAccountIds(Collection<UUID> professorIds) {
        if (professorIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UUID> found = identity.accountIds(new IdentityClient.ProfessorIds(professorIds)).accountIds();
        return found == null ? Map.of() : found;
    }
}
