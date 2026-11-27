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
 * {@link AccountsApi} while the client of the identity-service does not exist (EST-02 → EST-04, D51).
 *
 * <p>Only the account ids of the professor list answer "none" (the list still works, without the id).
 * Every other read decides something (who issued a report, D41; whether an account is an active
 * professor, RN015) and an empty answer would be a wrong answer, so it is refused with 503 like the
 * writes.
 *
 * <p>Writes are refused inside the transaction of the professor, which is then undone, because the
 * account would not follow (D15); in the microservices they become the sagas of the orchestrator
 * (ORQ-02 to ORQ-04, D52). Editing a professor without changing the e-mail does not touch the account
 * and keeps working.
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
