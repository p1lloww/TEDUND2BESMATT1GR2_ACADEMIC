package br.edu.ucsal.as.scea.academic.client;

import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import br.edu.ucsal.as.scea.identity.api.CreateAccountCommand;
import br.edu.ucsal.as.scea.identity.api.CreatedAccount;
import br.edu.ucsal.as.scea.shared.exception.ServiceUnavailableException;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@link AccountsApi} while the client of the identity-service does not exist (EST-02 → EST-04, D52).
 *
 * <p>Only the account ids of the professor list answer "none" (the list still works, without the id).
 * Every other read decides something (who issued a report, D41; whether an account is an active
 * professor, RN015) and an empty answer would be a wrong answer, so it is refused with 503 like the
 * writes.
 *
 * <p>Since the EST-05 the changes of a professor no longer call the account: the sagas of the orchestrator
 * call both services (ORQ-02 to ORQ-04, D53). The writes below are kept only to honour the interface.
 */
@Component
class PendingAccountsApi implements AccountsApi {

    static final String UNAVAILABLE =
            "O serviço de contas de acesso está indisponível. Tente novamente mais tarde.";

    @Override
    public CreatedAccount createForProfessor(CreateAccountCommand command) {
        throw new ServiceUnavailableException(UNAVAILABLE);
    }

    @Override
    public void updateLogin(UUID professorId, String newEmail) {
        throw new ServiceUnavailableException(UNAVAILABLE);
    }

    @Override
    public void deactivateAccount(UUID professorId) {
        throw new ServiceUnavailableException(UNAVAILABLE);
    }

    @Override
    public Optional<UUID> findProfessorId(UUID accountId) {
        throw new ServiceUnavailableException(UNAVAILABLE);
    }

    @Override
    public Optional<String> findLoginEmail(UUID accountId) {
        throw new ServiceUnavailableException(UNAVAILABLE);
    }

    @Override
    public Map<UUID, UUID> findAccountIds(Collection<UUID> professorIds) {
        return Map.of();
    }
}
