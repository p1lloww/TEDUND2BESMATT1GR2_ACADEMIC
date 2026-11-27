package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rules that the course keeps by itself (D24): no database and no Spring, only the entities.
 */
class CourseTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 9);

    private final Institution ucsal = new Institution(
            "UCSal", "Universidade Católica do Salvador", "contato@ucsal.br", "7132038000", TODAY.minusYears(1));
    private final AcademicCenter ccet = withId(new AcademicCenter(
            ucsal, "CCET", "ccet@ucsal.br", "7132038100", TODAY.minusMonths(6)));
    private final Shift morning = withId(new Shift("Matutino"));
    private final Shift evening = withId(new Shift("Noturno"));
    private final Course engineering = withId(new Course(
            ccet, "ESW", "Engenharia de Software", List.of(morning), TODAY.minusMonths(3)));

    // ---------------------------------------------------------------- course and shifts

    @Test
    void newCourseIsActiveInTheCenterWithItsShifts() {
        assertThat(engineering.isActive()).isTrue();
        assertThat(engineering.getCenter()).isSameAs(ccet);
        assertThat(engineering.getShifts()).containsExactly(morning);
    }

    @Test
    void courseNeedsAtLeastOneShift() {
        assertThatThrownBy(() -> new Course(ccet, "ADM", "Administração", List.of(), TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Informe ao menos um turno.");
    }

    @Test
    void inactiveShiftCannotBeAdded() {
        evening.deactivate();

        assertThatThrownBy(() -> engineering.update("ESW", "Engenharia de Software", List.of(morning, evening)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O turno Noturno está inativo e não pode ser vinculado ao curso.");
        assertThat(engineering.getShifts()).containsExactly(morning);
    }

    @Test
    void shiftAlreadyOfferedStaysEvenIfDeactivatedLater() {
        morning.deactivate();

        engineering.update("ESW", "Engenharia de Software (novo currículo)", List.of(morning, evening));

        assertThat(engineering.getShifts()).containsExactlyInAnyOrder(morning, evening);
        assertThat(engineering.getDescription()).isEqualTo("Engenharia de Software (novo currículo)");
    }

    @Test
    void inactiveCourseDoesNotReceiveNewShift() {
        engineering.deactivate();

        assertThatThrownBy(() -> engineering.update("ESW", "Engenharia de Software", List.of(morning, evening)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O curso está inativo e não pode receber novos vínculos.");
        assertThat(engineering.getShifts()).containsExactly(morning);
    }

    @Test
    void inactiveCourseKeepsItsShiftsOnUpdate() {
        engineering.deactivate();

        engineering.update("ESW", "Engenharia de Software (descontinuado)", List.of(morning));

        assertThat(engineering.getShifts()).containsExactly(morning);
        assertThat(engineering.getDescription()).isEqualTo("Engenharia de Software (descontinuado)");
    }

    @Test
    void deactivateTwiceIsRefused() {
        engineering.deactivate();

        assertThat(engineering.getStatus()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThatThrownBy(engineering::deactivate)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O curso já está inativo.");
    }

    // ---------------------------------------------------------------- coordinator (D19)

    @Test
    void assignCoordinatorEndsTheCurrentOneAndKeepsTheHistory() {
        CourseCoordinator first = engineering.assignCoordinator(professorOf(ccet, "Ana"), TODAY.minusMonths(2));

        CourseCoordinator second = engineering.assignCoordinator(professorOf(ccet, "Bruno"), TODAY);

        assertThat(first.getEndedAt()).isEqualTo(TODAY);
        assertThat(engineering.currentCoordinator()).contains(second);
        assertThat(engineering.getCoordinators()).containsExactly(second, first);
    }

    @Test
    void coordinatorMustBeProfessorOfTheCourseCenter() {
        AcademicCenter cedu = withId(new AcademicCenter(ucsal, "CEDU", "cedu@ucsal.br", "7132038200", TODAY));

        assertThatThrownBy(() -> engineering.assignCoordinator(professorOf(cedu, "Carla"), TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O coordenador deve ser um docente do CA do curso.");
    }

    @Test
    void currentCoordinatorCannotBeAssignedAgain() {
        Professor ana = professorOf(ccet, "Ana");
        engineering.assignCoordinator(ana, TODAY.minusMonths(2));

        assertThatThrownBy(() -> engineering.assignCoordinator(ana, TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Este docente já é o coordenador vigente.");
    }

    @Test
    void inactiveProfessorCannotBeCoordinator() {
        Professor ana = professorOf(ccet, "Ana");
        ReflectionTestUtils.setField(ana, "status", RegistrationStatus.INACTIVE);

        assertThatThrownBy(() -> engineering.assignCoordinator(ana, TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O docente está inativo e não pode ser coordenador.");
    }

    @Test
    void inactiveCourseDoesNotReceiveCoordinator() {
        engineering.deactivate();

        assertThatThrownBy(() -> engineering.assignCoordinator(professorOf(ccet, "Ana"), TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("O curso está inativo e não pode receber novos vínculos.");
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
