package br.edu.ucsal.as.scea.identity.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The reads of the access accounts that the academic-service needs from the identity-service (D16, EST-04): the
 * account of each professor in the lists, the professor of an account and the login e-mail of the issuer of the
 * reports. Implemented over HTTP by {@code HttpAccountsApi}.
 *
 * <p>In the monolith this API also created, renamed and blocked the account of a professor in the same transaction
 * (D15); in the microservices those writes are steps of the sagas of the orchestrator (ORQ-02 to ORQ-04, D53).
 * No password crosses this API (D25).
 */
public interface AccountsApi {

    /**
     * Professor linked to an access account (D15).
     *
     * @return empty when the account does not exist or has no professor, like the initial administrator
     */
    Optional<UUID> findProfessorId(UUID accountId);

    /**
     * Login e-mail of an access account, in any status. It identifies who did something when the
     * account has no professor, like the initial administrator (RN010, D41).
     *
     * @return empty when the account does not exist
     */
    Optional<String> findLoginEmail(UUID accountId);

    /**
     * Access accounts of the professors, in one query (EST-11). Academic Structure shows the id in
     * the professor data, so the administrator screen can call the account routes (RF019, D25).
     *
     * @return professor id → account id; a professor without account is left out
     */
    Map<UUID, UUID> findAccountIds(Collection<UUID> professorIds);
}
