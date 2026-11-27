package br.edu.ucsal.as.scea.academic.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.edu.ucsal.as.scea.identity.api.CreateAccountCommand;
import br.edu.ucsal.as.scea.shared.exception.ServiceUnavailableException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Stand-ins of the identity and spaces clients until the EST-04 (D51). */
class PendingClientsTest {

    private final PendingAccountsApi accounts = new PendingAccountsApi();
    private final PendingCenterSpacesQuery spaces = new PendingCenterSpacesQuery();

    /** Only decorates the professor list: without it the list still works, without the account id. */
    @Test
    void accountIdsOfTheProfessorListAnswerNone() {
        assertThat(accounts.findAccountIds(List.of(UUID.randomUUID()))).isEmpty();
    }

    /** These answers decide something (report issuer, D41; professor of the account, RN015): never guessed. */
    @Test
    void readsThatDecideSomethingAreRefusedWith503() {
        UUID accountId = UUID.randomUUID();

        assertThatThrownBy(() -> accounts.findProfessorId(accountId)).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> accounts.findLoginEmail(accountId)).isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void changesOfTheAccountsAreRefusedWith503() {
        UUID professorId = UUID.randomUUID();

        assertThatThrownBy(() -> accounts.createForProfessor(
                new CreateAccountCommand(professorId, "joao@ucsal.br")))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(PendingAccountsApi.UNAVAILABLE);
        assertThatThrownBy(() -> accounts.updateLogin(professorId, "joao.novo@ucsal.br"))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> accounts.deactivateAccount(professorId))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    /** Answering "no active space" would let a CA with active spaces be deactivated (D28). */
    @Test
    void activeSpacesOfACenterAreNeverGuessed() {
        assertThatThrownBy(() -> spaces.hasActiveSpaces(UUID.randomUUID()))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage(PendingCenterSpacesQuery.UNAVAILABLE);
    }
}
