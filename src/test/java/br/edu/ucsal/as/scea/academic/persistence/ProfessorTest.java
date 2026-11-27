package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rules that the professor keeps by itself (D24): no database and no Spring, only the entities.
 */
class ProfessorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);
    private static final Instant NOW = Instant.parse("2026-10-10T13:00:00Z");
    private static final UUID ADMIN = UUID.randomUUID();

    private final Institution ucsal = new Institution(
            "UCSal", "Universidade Católica do Salvador", "contato@ucsal.br", "7132038000", TODAY.minusYears(1));
    private final AcademicCenter ccet = new AcademicCenter(
            ucsal, "CCET", "ccet@ucsal.br", "7132038100", TODAY.minusMonths(6));
    private final Professor ana = new Professor(
            " M-1 ", " Ana Souza ", " Ana@UCSal.br ", "71999990000", ccet, TODAY);

    // ---------------------------------------------------------------- registration and edition

    @Test
    void newProfessorIsActiveInTheCenterWithoutHistory() {
        assertThat(ana.isActive()).isTrue();
        assertThat(ana.getStatus()).isEqualTo(RegistrationStatus.ACTIVE);
        assertThat(ana.getCenter()).isSameAs(ccet);
        assertThat(ana.getRegisteredAt()).isEqualTo(TODAY);
        assertThat(ana.getStatusHistory()).isEmpty();
    }

    @Test
    void dataIsStoredWithoutSurroundingSpacesAndTheEmailKeepsItsCase() {
        assertThat(ana.getRegistrationNumber()).isEqualTo("M-1");
        assertThat(ana.getFullName()).isEqualTo("Ana Souza");
        assertThat(ana.getEmail()).isEqualTo("Ana@UCSal.br");
    }

    @Test
    void professorNeedsACenter() {
        // RN006: every professor belongs to exactly one CA.
        assertThatThrownBy(() -> new Professor("M-2", "Bruno", "bruno@ucsal.br", "71999990000", null, TODAY))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void updateChangesTheDataButNotTheCenterNorTheStatus() {
        ana.update("M-10", "Ana Souza Lima", "ana.lima@ucsal.br", "71988880000");

        assertThat(ana.getRegistrationNumber()).isEqualTo("M-10");
        assertThat(ana.getFullName()).isEqualTo("Ana Souza Lima");
        assertThat(ana.getEmail()).isEqualTo("ana.lima@ucsal.br");
        assertThat(ana.getPhone()).isEqualTo("71988880000");
        assertThat(ana.getCenter()).isSameAs(ccet);
        assertThat(ana.isActive()).isTrue();
    }

    @Test
    void anyDifferenceInTheEmailChangesTheLogin() {
        // The login is a copy of the e-mail (D15): even a change of case is copied to the account.
        assertThat(ana.isEmailChangedTo("Ana@UCSal.br ")).isFalse();
        assertThat(ana.isEmailChangedTo("ana@ucsal.br")).isTrue();
        assertThat(ana.isEmailChangedTo("ana.lima@ucsal.br")).isTrue();
    }

    // ---------------------------------------------------------------- deactivation (RF017, RN009)

    @Test
    void deactivateRecordsReasonDateAndAdministratorInTheHistory() {
        ProfessorStatusHistory entry = ana.deactivate("  Afastamento para doutorado  ", ADMIN, NOW);

        assertThat(ana.isActive()).isFalse();
        assertThat(ana.getStatus()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(ana.getStatusHistory()).containsExactly(entry);
        assertThat(entry.getStatus()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(entry.getReason()).isEqualTo("Afastamento para doutorado");
        assertThat(entry.getChangedAt()).isEqualTo(NOW);
        assertThat(entry.getChangedByAccountId()).isEqualTo(ADMIN);
    }

    @Test
    void deactivateRequiresAReason() {
        for (String reason : new String[] {null, "", "   "}) {
            assertThatThrownBy(() -> ana.deactivate(reason, ADMIN, NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Informe o motivo da inativação.")
                    .extracting("field").isEqualTo("reason");
        }
        assertThat(ana.isActive()).isTrue();
        assertThat(ana.getStatusHistory()).isEmpty();
    }

    @Test
    void deactivateRefusesAReasonLongerThanTheColumn() {
        String longReason = "x".repeat(Professor.REASON_MAX_LENGTH + 1);

        assertThatThrownBy(() -> ana.deactivate(longReason, ADMIN, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("field").isEqualTo("reason");
        assertThat(ana.isActive()).isTrue();
    }

    @Test
    void inactiveProfessorCannotBeDeactivatedAgain() {
        ana.deactivate("Desligamento", ADMIN, NOW);

        assertThatThrownBy(() -> ana.deactivate("Outro motivo", ADMIN, NOW.plusSeconds(60)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O docente já está inativo.");
        assertThat(ana.getStatusHistory()).hasSize(1);
    }

    @Test
    void historyIsReadOnly() {
        ana.deactivate("Desligamento", ADMIN, NOW);

        assertThatThrownBy(() -> ana.getStatusHistory().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // ---------------------------------------------------------------- compensations of the sagas (EST-05, D55)

    @Test
    void reactivateUndoesTheDeactivationWithANewEntryInTheHistory() {
        ana.deactivate("Afastamento", ADMIN, NOW);

        ProfessorStatusHistory entry = ana.reactivate("Inativação desfeita", ADMIN, NOW.plusSeconds(1));

        assertThat(ana.isActive()).isTrue();
        assertThat(entry.getStatus()).isEqualTo(RegistrationStatus.ACTIVE);
        // The history only grows: newest first, the deactivation is kept.
        assertThat(ana.getStatusHistory()).extracting(ProfessorStatusHistory::getStatus)
                .containsExactly(RegistrationStatus.ACTIVE, RegistrationStatus.INACTIVE);
    }

    @Test
    void reactivateAnActiveProfessorIsRefused() {
        assertThatThrownBy(() -> ana.reactivate("Inativação desfeita", ADMIN, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O docente já está ativo.");
        assertThat(ana.getStatusHistory()).isEmpty();
    }

    @Test
    void restoreEmailGivesBackThePreviousOne() {
        ana.update("M-1", "Ana Souza", "ana.nova@ucsal.br", "71999990000");

        ana.restoreEmail(" Ana@UCSal.br ");

        assertThat(ana.getEmail()).isEqualTo("Ana@UCSal.br");
    }

    @Test
    void onlyAProfessorAsRegisteredMayBeRemoved() {
        ana.requireRemovableAfterFailedRegistration();

        ana.deactivate("Afastamento", ADMIN, NOW);
        assertThatThrownBy(ana::requireRemovableAfterFailedRegistration)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O docente já tem histórico de situação e não pode ser removido.");
        ana.reactivate("Inativação desfeita", ADMIN, NOW.plusSeconds(1));
        assertThatThrownBy(ana::requireRemovableAfterFailedRegistration).isInstanceOf(BusinessRuleException.class);
    }
}
