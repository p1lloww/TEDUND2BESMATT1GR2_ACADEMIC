package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rules that the CA keeps by itself (D24): no database and no Spring, only the entities.
 */
class AcademicCenterTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 9);

    private final Institution ucsal = new Institution(
            "UCSal", "Universidade Católica do Salvador", "contato@ucsal.br", "7132038000", TODAY.minusYears(1));
    private final AcademicCenter ccet = withId(new AcademicCenter(
            ucsal, "CCET", "ccet@ucsal.br", "7132038100", TODAY.minusMonths(6)));

    // ---------------------------------------------------------------- CA

    @Test
    void newCenterIsActiveAndBelongsToTheInstitution() {
        assertThat(ccet.isActive()).isTrue();
        assertThat(ccet.getInstitution()).isSameAs(ucsal);
        assertThat(ccet.currentCoordinator()).isEmpty();
    }

    @Test
    void institutionIsRequired() {
        assertThatThrownBy(() -> new AcademicCenter(null, "CCET", "a@b.com", "7132038100", TODAY))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void deactivateTwiceIsRefused() {
        ccet.deactivate();

        assertThat(ccet.getStatus()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThatThrownBy(ccet::deactivate)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O CA já está inativo.");
    }

    // ---------------------------------------------------------------- coordinator (RN004, D19)

    @Test
    void assignCoordinatorEndsTheCurrentOneAndKeepsTheHistory() {
        Professor ana = professorOf(ccet, "Ana");
        Professor bruno = professorOf(ccet, "Bruno");
        CenterCoordinator first = ccet.assignCoordinator(ana, TODAY.minusMonths(3));

        CenterCoordinator second = ccet.assignCoordinator(bruno, TODAY);

        assertThat(first.getEndedAt()).isEqualTo(TODAY);
        assertThat(ccet.currentCoordinator()).contains(second);
        assertThat(ccet.getCoordinators()).containsExactly(second, first);
    }

    @Test
    void currentCoordinatorCannotBeAssignedAgain() {
        Professor ana = professorOf(ccet, "Ana");
        ccet.assignCoordinator(ana, TODAY.minusMonths(3));

        assertThatThrownBy(() -> ccet.assignCoordinator(ana, TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Este docente já é o coordenador vigente.");
    }

    @Test
    void coordinatorMustBeProfessorOfTheSameCenter() {
        AcademicCenter cedu = withId(new AcademicCenter(ucsal, "CEDU", "cedu@ucsal.br", "7132038200", TODAY));
        Professor fromAnotherCenter = professorOf(cedu, "Carla");

        assertThatThrownBy(() -> ccet.assignCoordinator(fromAnotherCenter, TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O coordenador deve ser um docente deste CA.");
    }

    @Test
    void sameCenterIsRecognizedByIdEvenAsAnotherObject() {
        // Hibernate may give the professor's CA as a proxy: another object with the same id.
        AcademicCenter sameCenterOtherObject = new AcademicCenter(ucsal, "CCET", "ccet@ucsal.br", "7132038100", TODAY);
        ReflectionTestUtils.setField(sameCenterOtherObject, "id", ccet.getId());
        Professor ana = professorOf(sameCenterOtherObject, "Ana");

        assertThat(ccet.assignCoordinator(ana, TODAY).isCurrent()).isTrue();
    }

    @Test
    void inactiveProfessorCannotBeCoordinator() {
        Professor ana = professorOf(ccet, "Ana");
        ReflectionTestUtils.setField(ana, "status", RegistrationStatus.INACTIVE);

        assertThatThrownBy(() -> ccet.assignCoordinator(ana, TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O docente está inativo e não pode ser coordenador.");
    }

    @Test
    void inactiveCenterDoesNotReceiveCoordinator() {
        Professor ana = professorOf(ccet, "Ana");
        ccet.deactivate();

        assertThatThrownBy(() -> ccet.assignCoordinator(ana, TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O CA está inativo e não pode receber novos vínculos.");
    }

    // ---------------------------------------------------------------- helpers

    private static Professor professorOf(AcademicCenter center, String name) {
        return withId(new Professor("M-" + name, name, name.toLowerCase() + "@ucsal.br", "71999990000",
                center, TODAY.minusYears(1)));
    }

    /** Simulates the id that JPA would generate. */
    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
