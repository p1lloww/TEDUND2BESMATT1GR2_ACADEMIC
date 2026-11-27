package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.academic.api.ProfessorSummary;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Public API of the Academic Structure (RN008, RN015, RN030, D26) with the repositories and Identity replaced by mocks. */
@ExtendWith(MockitoExtension.class)
class AcademicApiImplTest {

    @Mock
    private AcademicCenterRepository centers;
    @Mock
    private ProfessorRepository professors;
    @Mock
    private AccountsApi accounts;

    @InjectMocks
    private AcademicApiImpl api;

    @Test
    void findCenterInstitutionIdReturnsTheInstitutionOfTheCenter() {
        UUID centerId = UUID.randomUUID();
        UUID institutionId = UUID.randomUUID();
        when(centers.findInstitutionIdById(centerId)).thenReturn(Optional.of(institutionId));

        assertThat(api.findCenterInstitutionId(centerId)).contains(institutionId);
    }

    @Test
    void findCenterInstitutionIdIsEmptyForUnknownCenter() {
        UUID unknown = UUID.randomUUID();
        when(centers.findInstitutionIdById(unknown)).thenReturn(Optional.empty());

        assertThat(api.findCenterInstitutionId(unknown)).isEmpty();
    }

    @Test
    void isCenterActiveFollowsTheStatusOfTheCenter() {
        Institution ucsal = new Institution("UCSal", "Universidade Católica do Salvador", "contato@ucsal.br",
                "7132038000", LocalDate.of(2025, 10, 9));
        AcademicCenter ccet = new AcademicCenter(ucsal, "CCET", "ccet@ucsal.br", "7132038100", LocalDate.of(2026, 4, 9));
        UUID centerId = UUID.randomUUID();
        when(centers.findById(centerId)).thenReturn(Optional.of(ccet));

        assertThat(api.isCenterActive(centerId)).isTrue();
        ccet.deactivate();
        assertThat(api.isCenterActive(centerId)).isFalse();
    }

    @Test
    void isCenterActiveIsFalseForUnknownCenter() {
        UUID unknown = UUID.randomUUID();
        when(centers.findById(unknown)).thenReturn(Optional.empty());

        assertThat(api.isCenterActive(unknown)).isFalse();
    }

    @Test
    void findActiveAccountCenterIdReturnsTheCenterOfTheProfessorOfTheAccount() {
        AcademicCenter ccet = new AcademicCenter(new Institution("UCSal", "Universidade Católica do Salvador",
                "contato@ucsal.br", "7132038000", LocalDate.of(2025, 10, 9)), "CCET", "ccet@ucsal.br", "7132038100",
                LocalDate.of(2026, 4, 9));
        UUID centerId = UUID.randomUUID();
        ReflectionTestUtils.setField(ccet, "id", centerId);
        Professor ana = new Professor("M-1", "Ana", "ana@ucsal.br", "71999990000", ccet, LocalDate.of(2026, 5, 4));
        UUID accountId = UUID.randomUUID();
        UUID professorId = UUID.randomUUID();
        when(accounts.findProfessorId(accountId)).thenReturn(Optional.of(professorId));
        when(professors.findById(professorId)).thenReturn(Optional.of(ana));

        assertThat(api.findActiveAccountCenterId(accountId)).contains(centerId);
        ReflectionTestUtils.setField(ana, "status", RegistrationStatus.INACTIVE);
        assertThat(api.findActiveAccountCenterId(accountId)).isEmpty();
    }

    @Test
    void findActiveAccountCenterIdIsEmptyForAccountWithoutProfessor() {
        // e.g. the initial administrator (D15)
        UUID adminAccount = UUID.randomUUID();
        when(accounts.findProfessorId(adminAccount)).thenReturn(Optional.empty());

        assertThat(api.findActiveAccountCenterId(adminAccount)).isEmpty();
        verifyNoInteractions(professors);
    }

    // ---------------------------------------------------------------- requester (SOL-02, RF039, RN030)

    @Test
    void findActiveAccountProfessorReturnsTheRequesterWithCenterAndInstitution() {
        Institution ucsal = new Institution("UCSal", "Universidade Católica do Salvador", "contato@ucsal.br",
                "7132038000", LocalDate.of(2025, 10, 9));
        UUID institutionId = UUID.randomUUID();
        ReflectionTestUtils.setField(ucsal, "id", institutionId);
        AcademicCenter ccet = new AcademicCenter(ucsal, "CCET", "ccet@ucsal.br", "7132038100", LocalDate.of(2026, 4, 9));
        UUID centerId = UUID.randomUUID();
        ReflectionTestUtils.setField(ccet, "id", centerId);
        Professor ana = new Professor("M-1", "Ana Souza", "ana@ucsal.br", "71999990000", ccet, LocalDate.of(2026, 5, 4));
        UUID professorId = UUID.randomUUID();
        ReflectionTestUtils.setField(ana, "id", professorId);
        UUID accountId = UUID.randomUUID();
        when(accounts.findProfessorId(accountId)).thenReturn(Optional.of(professorId));
        when(professors.findById(professorId)).thenReturn(Optional.of(ana));

        assertThat(api.findActiveAccountProfessor(accountId))
                .contains(new ProfessorSummary(professorId, "Ana Souza", centerId, "CCET", institutionId));
        ReflectionTestUtils.setField(ana, "status", RegistrationStatus.INACTIVE);
        assertThat(api.findActiveAccountProfessor(accountId)).isEmpty();
    }

    @Test
    void findActiveAccountProfessorIsEmptyForAccountWithoutProfessor() {
        // e.g. the initial administrator (D15): does not register requests (RN030).
        UUID adminAccount = UUID.randomUUID();
        when(accounts.findProfessorId(adminAccount)).thenReturn(Optional.empty());

        assertThat(api.findActiveAccountProfessor(adminAccount)).isEmpty();
        verifyNoInteractions(professors);
    }

    @Test
    void findActiveAccountCenterIdIsEmptyForUnknownProfessor() {
        UUID accountId = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        when(accounts.findProfessorId(accountId)).thenReturn(Optional.of(unknown));
        when(professors.findById(unknown)).thenReturn(Optional.empty());

        assertThat(api.findActiveAccountCenterId(accountId)).isEmpty();
    }

    // ---------------------------------------------------------------- several professors (SOL-04)

    @Test
    void findProfessorsReturnsEachProfessorActiveOrNot() {
        Institution ucsal = new Institution("UCSal", "Universidade Católica do Salvador", "contato@ucsal.br",
                "7132038000", LocalDate.of(2025, 10, 9));
        ReflectionTestUtils.setField(ucsal, "id", UUID.randomUUID());
        AcademicCenter ccet = new AcademicCenter(ucsal, "CCET", "ccet@ucsal.br", "7132038100", LocalDate.of(2026, 4, 9));
        ReflectionTestUtils.setField(ccet, "id", UUID.randomUUID());
        Professor ana = professor(ccet, "Ana Souza");
        Professor bruno = professor(ccet, "Bruno Lima");
        // An inactive professor keeps the name in the lists of the requests made before.
        ReflectionTestUtils.setField(bruno, "status", RegistrationStatus.INACTIVE);
        UUID unknown = UUID.randomUUID();
        Set<UUID> ids = Set.of(ana.getId(), bruno.getId(), unknown);
        when(professors.findAllById(ids)).thenReturn(List.of(ana, bruno));

        assertThat(api.findProfessors(ids))
                .containsOnlyKeys(ana.getId(), bruno.getId())
                .hasEntrySatisfying(bruno.getId(), summary -> assertThat(summary.fullName()).isEqualTo("Bruno Lima"))
                .hasEntrySatisfying(ana.getId(), summary -> assertThat(summary.centerName()).isEqualTo("CCET"));
    }

    @Test
    void findProfessorsOfNobodyDoesNotQuery() {
        assertThat(api.findProfessors(Set.of())).isEmpty();
        verifyNoInteractions(professors);
    }

    private static Professor professor(AcademicCenter center, String name) {
        Professor professor = new Professor("M-" + name.charAt(0), name, name.charAt(0) + "@ucsal.br", "71999990000",
                center, LocalDate.of(2026, 5, 4));
        ReflectionTestUtils.setField(professor, "id", UUID.randomUUID());
        return professor;
    }
}
