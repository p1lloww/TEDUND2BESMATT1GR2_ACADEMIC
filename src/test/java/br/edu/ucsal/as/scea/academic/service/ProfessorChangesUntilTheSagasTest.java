package br.edu.ucsal.as.scea.academic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.edu.ucsal.as.scea.TestcontainersConfiguration;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionRepository;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateProfessorRequest;
import br.edu.ucsal.as.scea.shared.exception.ServiceUnavailableException;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Until the client of the identity-service (EST-04) and the sagas (ORQ-02 to ORQ-04), the changes of a
 * professor that also change the account are refused with 503 and leave nothing half done (D51, D52).
 * Not {@code @Transactional}: the service commits or rolls back on its own, as in production.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProfessorChangesUntilTheSagasTest {

    private static final UUID ADMIN = UUID.randomUUID();

    @Autowired
    private ProfessorService service;

    @Autowired
    private ProfessorRepository professors;

    @Autowired
    private AcademicCenterRepository centers;

    @Autowired
    private InstitutionRepository institutions;

    private AcademicCenter center;
    private Professor professor;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Institution institution = institutions.saveAndFlush(new Institution("S-" + suffix, "IES Saga " + suffix,
                "ies-" + suffix + "@ucsal.br", "7132038000", LocalDate.now()));
        center = centers.saveAndFlush(new AcademicCenter(institution, "CA Saga " + suffix, "ca-" + suffix + "@ucsal.br",
                "7132038100", LocalDate.now()));
        professor = professors.saveAndFlush(new Professor("M-" + suffix, "Maria Saga", "maria-" + suffix + "@ucsal.br",
                "71999990000", center, LocalDate.now()));
    }

    @AfterEach
    void tearDown() {
        professors.deleteAll();
        centers.deleteAll();
        institutions.deleteAll();
    }

    @Test
    void registrationIsUndoneWhenTheAccountCannotBeCreated() {
        CreateProfessorRequest request = new CreateProfessorRequest(center.getId(), "M-NOVO", "João Novo",
                "joao.novo@ucsal.br", "71988887777");

        assertThatThrownBy(() -> service.create(ADMIN, request)).isInstanceOf(ServiceUnavailableException.class);

        assertThat(professors.findAll()).extracting(Professor::getEmail).doesNotContain("joao.novo@ucsal.br");
    }

    @Test
    void emailChangeIsUndoneWhenTheLoginCannotFollow() {
        UpdateProfessorRequest request = new UpdateProfessorRequest(professor.getRegistrationNumber(),
                professor.getFullName(), "maria.nova@ucsal.br", professor.getPhone());

        assertThatThrownBy(() -> service.update(ADMIN, professor.getId(), request))
                .isInstanceOf(ServiceUnavailableException.class);

        assertThat(professors.findById(professor.getId()).orElseThrow().getEmail()).isEqualTo(professor.getEmail());
    }

    @Test
    void editionWithoutChangingTheEmailKeepsWorking() {
        UpdateProfessorRequest request = new UpdateProfessorRequest(professor.getRegistrationNumber(),
                "Maria Saga da Silva", professor.getEmail(), professor.getPhone());

        service.update(ADMIN, professor.getId(), request);

        assertThat(professors.findById(professor.getId()).orElseThrow().getFullName()).isEqualTo("Maria Saga da Silva");
    }

    @Test
    void deactivationIsUndoneWhenTheAccountCannotBeBlocked() {
        assertThatThrownBy(() -> service.deactivate(ADMIN, professor.getId(), "Afastamento"))
                .isInstanceOf(ServiceUnavailableException.class);

        assertThat(professors.findById(professor.getId()).orElseThrow().getStatus()).isEqualTo(RegistrationStatus.ACTIVE);
    }
}
