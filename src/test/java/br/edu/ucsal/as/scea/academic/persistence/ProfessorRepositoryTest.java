package br.edu.ucsal.as.scea.academic.persistence;

import br.edu.ucsal.as.scea.TestcontainersConfiguration;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Professor and its status history against the real PostgreSQL (EST-04, RF018, RN027): the
 * mapping of the history and what only the database guarantees. Each test runs in a transaction
 * that is rolled back at the end.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class ProfessorRepositoryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);

    @Autowired
    private ProfessorRepository professors;

    @Autowired
    private InstitutionRepository institutions;

    @Autowired
    private AcademicCenterRepository centers;

    @Autowired
    private EntityManager entityManager;

    private AcademicCenter center;

    @BeforeEach
    void setUp() {
        Institution institution = institutions.saveAndFlush(new Institution("IES-T", "IES de Teste",
                "ies-teste@ucsal.br", "7132038000", TODAY));
        center = centers.saveAndFlush(new AcademicCenter(institution, "CA de Teste", "ca-teste@ucsal.br",
                "7132038100", TODAY));
    }

    @Test
    void deactivationSavesTheHistoryWithTheProfessor() {
        Professor professor = professors.saveAndFlush(professor("M-T1", "Docente.Teste@UCSal.br"));
        UUID admin = UUID.randomUUID();
        Instant now = Instant.parse("2026-10-10T13:00:00Z");

        professor.deactivate("Afastamento", admin, now);
        professors.saveAndFlush(professor);
        entityManager.clear();

        Professor reloaded = professors.findById(professor.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(reloaded.getStatusHistory()).singleElement().satisfies(entry -> {
            assertThat(entry.getId()).isNotNull();
            assertThat(entry.getStatus()).isEqualTo(RegistrationStatus.INACTIVE);
            assertThat(entry.getReason()).isEqualTo("Afastamento");
            assertThat(entry.getChangedAt()).isEqualTo(now);
            assertThat(entry.getChangedByAccountId()).isEqualTo(admin);
        });
    }

    @Test
    void emailChecksIgnoreCase() {
        Professor professor = professors.saveAndFlush(professor("M-T1", "Docente.Teste@UCSal.br"));

        assertThat(professors.existsByEmailIgnoreCase("docente.teste@ucsal.br")).isTrue();
        assertThat(professors.existsByEmailIgnoreCaseAndIdNot("DOCENTE.TESTE@UCSAL.BR", professor.getId())).isFalse();
        assertThat(professors.existsByEmailIgnoreCaseAndIdNot("docente.teste@ucsal.br", UUID.randomUUID())).isTrue();
        assertThat(professors.existsByEmailIgnoreCase("outro@ucsal.br")).isFalse();
    }

    @Test
    void theDatabaseRefusesTheSameEmailWithAnotherCase() {
        // RN027 by the unique index on lower(email), even if the check of the service is bypassed.
        professors.saveAndFlush(professor("M-T1", "docente.teste@ucsal.br"));

        assertThatThrownBy(() -> professors.saveAndFlush(professor("M-T2", "DOCENTE.TESTE@ucsal.br")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Professor professor(String registrationNumber, String email) {
        return new Professor(registrationNumber, "Docente de Teste", email, "71999990000", center, TODAY);
    }
}
