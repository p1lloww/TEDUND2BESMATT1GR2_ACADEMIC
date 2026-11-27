package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import br.edu.ucsal.as.scea.shared.exception.ConflictException;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rules that the IES keeps by itself (D24): no database and no Spring, only the entity.
 */
class InstitutionTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 8);

    private final Institution institution = new Institution(
            "UCSal", "Universidade Católica do Salvador", "contato@ucsal.br", "7132038000", TODAY.minusYears(1));

    // ---------------------------------------------------------------- IES

    @Test
    void newInstitutionIsActive() {
        assertThat(institution.isActive()).isTrue();
        assertThat(institution.getStatus()).isEqualTo(RegistrationStatus.ACTIVE);
    }

    @Test
    void deactivateTwiceIsRefused() {
        institution.deactivate();

        assertThat(institution.getStatus()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThatThrownBy(institution::deactivate)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("A IES já está inativa.");
    }

    // ---------------------------------------------------------------- rector (RN001)

    @Test
    void appointingRectorEndsTheCurrentOneAndKeepsTheHistory() {
        Rector first = institution.appointRector("Reitor Antigo", TODAY.minusYears(2));

        Rector second = institution.appointRector("Reitora Nova", TODAY);

        assertThat(first.getEndedAt()).isEqualTo(TODAY);
        assertThat(first.isCurrent()).isFalse();
        assertThat(institution.currentRector()).contains(second);
        assertThat(institution.getRectors()).containsExactly(second, first);
    }

    @Test
    void currentRectorCannotBeAppointedAgain() {
        institution.appointRector("Maria", TODAY.minusYears(1));

        assertThatThrownBy(() -> institution.appointRector("MARIA", TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Esta pessoa já é o reitor vigente.");
        assertThat(institution.getRectors()).hasSize(1);
    }

    @Test
    void inactiveInstitutionDoesNotReceiveRector() {
        institution.deactivate();

        assertThatThrownBy(() -> institution.appointRector("Maria", TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("A IES está inativa e não pode receber novos vínculos.");
    }

    @Test
    void rectorHistoryPutsTheCurrentFirstWhenDatesTie() {
        Rector replaced = institution.appointRector("Maria", TODAY);
        Rector current = institution.appointRector("Carlos", TODAY);
        reverseStoredOrder(institution, "rectors"); // the database returns same-day rows in any order

        assertThat(institution.getRectors()).containsExactly(current, replaced);
    }

    @Test
    void historyCannotBeChangedFromOutside() {
        assertThatThrownBy(() -> institution.getRectors().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // ---------------------------------------------------------------- pro-rectorates (RN002)

    @Test
    void addProRectorateAppointsTheProRector() {
        ProRectorate proRectorate = institution.addProRectorate("Graduação", "João", TODAY);

        assertThat(proRectorate.isActive()).isTrue();
        assertThat(proRectorate.currentAppointment()).hasValueSatisfying(appointment -> {
            assertThat(appointment.getProRectorName()).isEqualTo("João");
            assertThat(appointment.getStartedAt()).isEqualTo(TODAY);
        });
    }

    @Test
    void inactiveInstitutionDoesNotReceiveProRectorate() {
        institution.deactivate();

        assertThatThrownBy(() -> institution.addProRectorate("Graduação", "João", TODAY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("A IES está inativa e não pode receber novos vínculos.");
        assertThat(institution.getProRectorates()).isEmpty();
    }

    @Test
    void proRectorateNameIsUniqueInTheInstitution() {
        institution.addProRectorate("Graduação", "João", TODAY);

        assertThatThrownBy(() -> institution.addProRectorate("graduação", "Ana", TODAY))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Já existe uma pró-reitoria com este nome nesta IES.");
    }

    @Test
    void renameRefusesNameOfAnotherProRectorateButAcceptsItsOwn() {
        ProRectorate graduation = withId(institution.addProRectorate("Graduação", "João", TODAY));
        withId(institution.addProRectorate("Extensão", "Ana", TODAY));

        assertThatThrownBy(() -> institution.renameProRectorate(graduation.getId(), "Extensão"))
                .isInstanceOf(ConflictException.class);
        institution.renameProRectorate(graduation.getId(), "GRADUAÇÃO");
        assertThat(graduation.getName()).isEqualTo("GRADUAÇÃO");
    }

    @Test
    void unknownProRectorateIsNotFound() {
        assertThatThrownBy(() -> institution.proRectorate(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void appointingProRectorEndsTheCurrentOne() {
        ProRectorate proRectorate = institution.addProRectorate("Graduação", "João", TODAY.minusYears(1));
        ProRectorateAppointment first = proRectorate.currentAppointment().orElseThrow();

        ProRectorateAppointment second = proRectorate.appointProRector("Ana", TODAY);

        assertThat(first.getEndedAt()).isEqualTo(TODAY);
        assertThat(proRectorate.currentAppointment()).contains(second);
        assertThat(proRectorate.getAppointments()).containsExactly(second, first);
    }

    @Test
    void appointmentHistoryPutsTheCurrentFirstWhenDatesTie() {
        ProRectorate proRectorate = institution.addProRectorate("Graduação", "João", TODAY);
        ProRectorateAppointment replaced = proRectorate.currentAppointment().orElseThrow();
        ProRectorateAppointment current = proRectorate.appointProRector("Ana", TODAY);
        reverseStoredOrder(proRectorate, "appointments");

        assertThat(proRectorate.getAppointments()).containsExactly(current, replaced);
    }

    @Test
    void inactiveProRectorateDoesNotReceiveAppointment() {
        ProRectorate proRectorate = institution.addProRectorate("Graduação", "João", TODAY);
        proRectorate.deactivate();

        assertThatThrownBy(() -> proRectorate.appointProRector("Ana", TODAY))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(proRectorate::deactivate)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("A pró-reitoria já está inativa.");
    }

    @SuppressWarnings("unchecked")
    private static void reverseStoredOrder(Object entity, String field) {
        Collections.reverse((List<Object>) ReflectionTestUtils.getField(entity, field));
    }

    /** Simulates the id that JPA would generate. */
    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
