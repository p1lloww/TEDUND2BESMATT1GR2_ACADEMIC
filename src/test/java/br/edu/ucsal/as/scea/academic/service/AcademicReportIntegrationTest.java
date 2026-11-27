package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.TestcontainersConfiguration;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Course;
import br.edu.ucsal.as.scea.academic.persistence.CourseRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionRepository;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.persistence.Shift;
import br.edu.ucsal.as.scea.academic.persistence.ShiftRepository;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicStructureReport;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorsReport;
import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

/**
 * Reports of the administrator against the real PostgreSQL (EST-09, RF023, RF024).
 *
 * <p>What the mocks of {@code AcademicReportServiceTest} cannot prove: that the tree is put
 * together from rows really read from the database, with the lazy links (rector, pro-rectorates,
 * coordinators, shifts) loaded inside the transaction of the service, and that the PDF is rendered
 * from it. Only Identity is a mock. Each test runs in a transaction that is rolled back at the end;
 * the database may hold other records, so the test looks only for its own.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class AcademicReportIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 13);
    private static final UUID ADMIN = UUID.randomUUID();

    @Autowired
    private AcademicReportService service;
    @Autowired
    private AcademicReportPdf pdf;
    @Autowired
    private InstitutionRepository institutions;
    @Autowired
    private AcademicCenterRepository centers;
    @Autowired
    private CourseRepository courses;
    @Autowired
    private ProfessorRepository professors;
    @Autowired
    private ShiftRepository shifts;
    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private AccountsApi accounts;

    private String tag;
    private Professor ana;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        when(accounts.findLoginEmail(ADMIN)).thenReturn(Optional.of("admin@ucsal.br"));
        when(accounts.findProfessorId(ADMIN)).thenReturn(Optional.empty());

        Institution institution = new Institution("T" + tag, "IES de Teste " + tag, "ies@teste.br", "7132038000",
                TODAY);
        institution.appointRector("Reitor Antigo", TODAY.minusYears(1));
        institution.appointRector("Reitora de Teste", TODAY);
        institution.addProRectorate("Pesquisa", "Pró-reitora de Teste", TODAY);
        institution = institutions.saveAndFlush(institution);
        AcademicCenter center = centers.saveAndFlush(new AcademicCenter(institution, "CA de Teste " + tag,
                "ca@teste.br", "7132038100", TODAY));
        centers.saveAndFlush(new AcademicCenter(institution, "CA sem docentes " + tag, "ca2@teste.br",
                "7132038200", TODAY));
        ana = professors.saveAndFlush(new Professor("A" + tag, "Ana de Teste", "ana." + tag + "@teste.br",
                "71988880001", center, TODAY));
        Professor bruno = professors.saveAndFlush(new Professor("B" + tag, "Bruno de Teste",
                "bruno." + tag + "@teste.br", "71988880002", center, TODAY));
        bruno.deactivate("Fim do contrato", ADMIN, Instant.parse("2026-10-13T12:00:00Z"));
        professors.saveAndFlush(bruno);
        center.assignCoordinator(ana, TODAY);
        centers.saveAndFlush(center);
        Shift night = shifts.saveAndFlush(new Shift("Noturno " + tag));
        Shift morning = shifts.saveAndFlush(new Shift("Matutino " + tag));
        Course course = new Course(center, "ES" + tag, "Engenharia de Software", List.of(night, morning), TODAY);
        course.assignCoordinator(ana, TODAY);
        courses.saveAndFlush(course);
        entityManager.clear();
    }

    @Test
    void structureReportIsReadFromTheDatabaseWithTheCurrentLinks() {
        AcademicStructureReport report = service.academicStructureReport(ADMIN);

        AcademicStructureReport.ReportInstitution institution = report.institutions().stream()
                .filter(candidate -> candidate.acronym().equals("T" + tag)).findFirst().orElseThrow();
        assertThat(institution.rectorName()).isEqualTo("Reitora de Teste");
        assertThat(institution.proRectorates())
                .extracting(AcademicStructureReport.ReportProRectorate::proRectorName)
                .containsExactly("Pró-reitora de Teste");
        assertThat(institution.centers()).extracting(AcademicStructureReport.ReportCenter::name)
                .containsExactly("CA de Teste " + tag, "CA sem docentes " + tag);
        AcademicStructureReport.ReportCenter center = institution.centers().get(0);
        assertThat(center.coordinatorName()).isEqualTo("Ana de Teste");
        assertThat(center.courses()).hasSize(1);
        assertThat(center.courses().get(0).acronym()).isEqualTo("ES" + tag);
        assertThat(center.courses().get(0).shifts()).containsExactly("Matutino " + tag, "Noturno " + tag);
        assertThat(center.courses().get(0).coordinatorName()).isEqualTo("Ana de Teste");
        assertThat(institution.centers().get(1).courses()).isEmpty();
        assertThat(report.issuedBy().email()).isEqualTo("admin@ucsal.br");

        assertThat(pdf.render(report)).isNotEmpty();
    }

    @Test
    void professorsReportIsReadFromTheDatabaseWithEachProfessorInItsCenter() {
        ProfessorsReport report = service.professorsReport(ADMIN);

        ProfessorsReport.ReportInstitution institution = report.institutions().stream()
                .filter(candidate -> candidate.acronym().equals("T" + tag)).findFirst().orElseThrow();
        assertThat(institution.centers()).extracting(ProfessorsReport.ReportCenter::name)
                .containsExactly("CA de Teste " + tag);
        assertThat(institution.centers().get(0).professors())
                .extracting(ProfessorsReport.ReportProfessor::fullName, ProfessorsReport.ReportProfessor::status)
                .containsExactly(
                        tuple("Ana de Teste", RegistrationStatus.ACTIVE),
                        tuple("Bruno de Teste", RegistrationStatus.INACTIVE));
        assertThat(institution.centers().get(0).professors().get(0).id()).isEqualTo(ana.getId());
        assertThat(report.totalProfessors()).isGreaterThanOrEqualTo(2);

        assertThat(pdf.render(report)).isNotEmpty();
    }
}
