package br.edu.ucsal.as.scea.academic.service;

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
import br.edu.ucsal.as.scea.academic.service.dto.AcademicStructureReport;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorsReport;
import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/** Reports of the administrator (EST-09, RF023, RF024, RN010) with the repositories replaced by mocks. */
@ExtendWith(MockitoExtension.class)
class AcademicReportServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Bahia");
    private static final Instant NOW = Instant.parse("2026-10-13T18:30:45.987Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 13);
    private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-000000000009");

    @Mock
    private InstitutionRepository institutions;
    @Mock
    private AcademicCenterRepository centers;
    @Mock
    private CourseRepository courses;
    @Mock
    private ProfessorRepository professors;
    @Mock
    private AccountsApi accounts;

    private AcademicReportService service;

    private Institution ucsal;
    private Institution emptyInstitution;
    private AcademicCenter engineering;
    private AcademicCenter arts;
    private Professor ana;
    private Professor bruno;
    private Professor carla;

    @BeforeEach
    void setUp() {
        service = new AcademicReportService(institutions, centers, courses, professors, accounts,
                Clock.fixed(NOW, ZONE));
        lenient().when(accounts.findLoginEmail(ADMIN)).thenReturn(Optional.of("admin@ucsal.br"));
        lenient().when(accounts.findProfessorId(ADMIN)).thenReturn(Optional.empty());

        ucsal = withId(new Institution("UCSal", "Universidade Católica do Salvador", "contato@ucsal.br",
                "7132038000", TODAY));
        emptyInstitution = withId(new Institution("ABC", "IES sem centros", "abc@abc.br", "7130000000", TODAY));
        engineering = withId(new AcademicCenter(ucsal, "Escola de Engenharias", "eng@ucsal.br", "7132038100", TODAY));
        arts = withId(new AcademicCenter(ucsal, "Artes", "artes@ucsal.br", "7132038200", TODAY));
        ana = withId(new Professor("M-1", "Ana Souza", "ana@ucsal.br", "71988880001", engineering, TODAY));
        bruno = withId(new Professor("M-2", "bruno Lima", "bruno@ucsal.br", "71988880002", engineering, TODAY));
        carla = withId(new Professor("M-3", "Carla Dias", "carla@ucsal.br", "71988880003", arts, TODAY));

        lenient().when(institutions.findAll()).thenReturn(List.of(ucsal, emptyInstitution));
        lenient().when(centers.findAll()).thenReturn(List.of(engineering, arts));
        lenient().when(courses.findAll()).thenReturn(List.of());
        lenient().when(professors.findAll()).thenReturn(List.of(carla, bruno, ana));
    }

    // ---------------------------------------------------------------- structure (RF023)

    @Test
    void structureBringsEveryInstitutionWithItsCentersAndCoursesInOrder() {
        Shift night = withId(new Shift("Noturno"));
        Shift morning = withId(new Shift("Matutino"));
        Course software = withId(new Course(engineering, "ES", "Engenharia de Software", List.of(night, morning),
                TODAY));
        Course civil = withId(new Course(engineering, "EC", "Engenharia Civil", List.of(morning), TODAY));
        when(courses.findAll()).thenReturn(List.of(software, civil));

        AcademicStructureReport report = service.academicStructureReport(ADMIN);

        assertThat(report.institutions()).extracting(AcademicStructureReport.ReportInstitution::acronym)
                .containsExactly("ABC", "UCSal");
        AcademicStructureReport.ReportInstitution institution = report.institutions().get(1);
        assertThat(institution.id()).isEqualTo(ucsal.getId());
        assertThat(institution.name()).isEqualTo("Universidade Católica do Salvador");
        assertThat(institution.centralEmail()).isEqualTo("contato@ucsal.br");
        assertThat(institution.centers()).extracting(AcademicStructureReport.ReportCenter::name)
                .containsExactly("Artes", "Escola de Engenharias");

        AcademicStructureReport.ReportCenter center = institution.centers().get(1);
        assertThat(center.courses()).extracting(AcademicStructureReport.ReportCourse::acronym)
                .containsExactly("EC", "ES");
        AcademicStructureReport.ReportCourse course = center.courses().get(1);
        assertThat(course.description()).isEqualTo("Engenharia de Software");
        assertThat(course.shifts()).containsExactly("Matutino", "Noturno");
        assertThat(course.registeredAt()).isEqualTo(TODAY);
    }

    @Test
    void structureKeepsAnInstitutionWithoutCentersAndACenterWithoutCourses() {
        AcademicStructureReport report = service.academicStructureReport(ADMIN);

        assertThat(report.institutions().get(0).acronym()).isEqualTo("ABC");
        assertThat(report.institutions().get(0).centers()).isEmpty();
        assertThat(report.institutions().get(1).centers())
                .allSatisfy(center -> assertThat(center.courses()).isEmpty());
    }

    @Test
    void structureShowsOnlyWhoHoldsEachPositionNow() {
        ucsal.appointRector("Reitor Antigo", TODAY.minusYears(2));
        ucsal.appointRector("Reitora Atual", TODAY.minusDays(10));
        ucsal.addProRectorate("Pesquisa", "Pró-reitor Antigo", TODAY.minusYears(1))
                .appointProRector("Pró-reitora Atual", TODAY.minusDays(5));
        ucsal.addProRectorate("Extensão", "Pró-reitor de Extensão", TODAY);
        engineering.assignCoordinator(ana, TODAY.minusYears(1));
        engineering.assignCoordinator(bruno, TODAY.minusDays(3));
        Course software = withId(new Course(engineering, "ES", "Engenharia de Software",
                List.of(withId(new Shift("Noturno"))), TODAY));
        software.assignCoordinator(ana, TODAY);
        when(courses.findAll()).thenReturn(List.of(software));

        AcademicStructureReport.ReportInstitution institution =
                service.academicStructureReport(ADMIN).institutions().get(1);

        assertThat(institution.rectorName()).isEqualTo("Reitora Atual");
        assertThat(institution.proRectorates())
                .extracting(AcademicStructureReport.ReportProRectorate::name,
                        AcademicStructureReport.ReportProRectorate::proRectorName)
                .containsExactly(tuple("Extensão", "Pró-reitor de Extensão"),
                        tuple("Pesquisa", "Pró-reitora Atual"));
        AcademicStructureReport.ReportCenter center = institution.centers().get(1);
        assertThat(center.coordinatorName()).isEqualTo("bruno Lima");
        assertThat(center.courses().get(0).coordinatorName()).isEqualTo("Ana Souza");
    }

    @Test
    void structureLeavesThePositionEmptyWhileNobodyWasAppointed() {
        Course software = withId(new Course(engineering, "ES", "Engenharia de Software",
                List.of(withId(new Shift("Noturno"))), TODAY));
        when(courses.findAll()).thenReturn(List.of(software));

        AcademicStructureReport.ReportInstitution institution =
                service.academicStructureReport(ADMIN).institutions().get(1);

        assertThat(institution.rectorName()).isNull();
        assertThat(institution.proRectorates()).isEmpty();
        assertThat(institution.centers().get(1).coordinatorName()).isNull();
        assertThat(institution.centers().get(1).courses().get(0).coordinatorName()).isNull();
    }

    @Test
    void structureKeepsInactiveRecordsWithTheirStatus() {
        Course software = withId(new Course(arts, "MUS", "Música", List.of(withId(new Shift("Noturno"))), TODAY));
        software.deactivate();
        arts.deactivate();
        emptyInstitution.deactivate();
        when(courses.findAll()).thenReturn(List.of(software));

        AcademicStructureReport report = service.academicStructureReport(ADMIN);

        assertThat(report.institutions().get(0).status()).isEqualTo(RegistrationStatus.INACTIVE);
        AcademicStructureReport.ReportCenter center = report.institutions().get(1).centers().get(0);
        assertThat(center.status()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(center.courses().get(0).status()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(report.institutions().get(1).centers().get(1).status()).isEqualTo(RegistrationStatus.ACTIVE);
    }

    // ---------------------------------------------------------------- professors (RF024)

    @Test
    void professorsComeUnderTheirCenterAndInstitutionOrderedByName() {
        ProfessorsReport report = service.professorsReport(ADMIN);

        assertThat(report.totalProfessors()).isEqualTo(3);
        assertThat(report.institutions()).extracting(ProfessorsReport.ReportInstitution::acronym)
                .containsExactly("UCSal");
        List<ProfessorsReport.ReportCenter> reportCenters = report.institutions().get(0).centers();
        assertThat(reportCenters).extracting(ProfessorsReport.ReportCenter::name)
                .containsExactly("Artes", "Escola de Engenharias");
        assertThat(reportCenters.get(1).id()).isEqualTo(engineering.getId());
        assertThat(reportCenters.get(1).professors()).extracting(ProfessorsReport.ReportProfessor::fullName)
                .containsExactly("Ana Souza", "bruno Lima");

        ProfessorsReport.ReportProfessor professor = reportCenters.get(1).professors().get(0);
        assertThat(professor.id()).isEqualTo(ana.getId());
        assertThat(professor.registrationNumber()).isEqualTo("M-1");
        assertThat(professor.email()).isEqualTo("ana@ucsal.br");
        assertThat(professor.phone()).isEqualTo("71988880001");
        assertThat(professor.registeredAt()).isEqualTo(TODAY);
        assertThat(professor.status()).isEqualTo(RegistrationStatus.ACTIVE);
    }

    @Test
    void professorsReportKeepsTheInactiveOnesAndLeavesOutCentersWithoutProfessors() {
        carla.deactivate("Aposentadoria", ADMIN, NOW);
        when(professors.findAll()).thenReturn(List.of(carla));

        ProfessorsReport report = service.professorsReport(ADMIN);

        assertThat(report.totalProfessors()).isEqualTo(1);
        List<ProfessorsReport.ReportCenter> reportCenters = report.institutions().get(0).centers();
        assertThat(reportCenters).extracting(ProfessorsReport.ReportCenter::name).containsExactly("Artes");
        assertThat(reportCenters.get(0).professors().get(0).status()).isEqualTo(RegistrationStatus.INACTIVE);
    }

    @Test
    void professorsReportIsEmptyWhileNobodyWasRegistered() {
        when(professors.findAll()).thenReturn(List.of());

        ProfessorsReport report = service.professorsReport(ADMIN);

        assertThat(report.totalProfessors()).isZero();
        assertThat(report.institutions()).isEmpty();
    }

    // ---------------------------------------------------------------- issuer and time (RN010)

    @Test
    void theInitialAdministratorIsIdentifiedByTheLoginEmail() {
        AcademicStructureReport report = service.academicStructureReport(ADMIN);

        assertThat(report.issuedBy().accountId()).isEqualTo(ADMIN);
        assertThat(report.issuedBy().email()).isEqualTo("admin@ucsal.br");
        assertThat(report.issuedBy().name()).isNull();
    }

    @Test
    void anAdministratorWhoIsAlsoAProfessorIsIdentifiedByNameAndEmail() {
        when(accounts.findLoginEmail(ADMIN)).thenReturn(Optional.of("ana@ucsal.br"));
        when(accounts.findProfessorId(ADMIN)).thenReturn(Optional.of(ana.getId()));
        when(professors.findById(ana.getId())).thenReturn(Optional.of(ana));

        ProfessorsReport report = service.professorsReport(ADMIN);

        assertThat(report.issuedBy().name()).isEqualTo("Ana Souza");
        assertThat(report.issuedBy().email()).isEqualTo("ana@ucsal.br");
    }

    @Test
    void theIssueTimeComesFromTheApplicationClockInWholeSeconds() {
        Instant expected = Instant.parse("2026-10-13T18:30:45Z");

        assertThat(service.academicStructureReport(ADMIN).issuedAt()).isEqualTo(expected);
        assertThat(service.professorsReport(ADMIN).issuedAt()).isEqualTo(expected);
    }

    @Test
    void aReportIsNotIssuedWithoutKnowingWhoIssuedIt() {
        when(accounts.findLoginEmail(ADMIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.academicStructureReport(ADMIN))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.professorsReport(ADMIN))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
