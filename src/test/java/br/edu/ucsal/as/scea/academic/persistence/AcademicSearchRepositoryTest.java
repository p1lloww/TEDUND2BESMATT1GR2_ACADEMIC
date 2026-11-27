package br.edu.ucsal.as.scea.academic.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import br.edu.ucsal.as.scea.TestcontainersConfiguration;
import br.edu.ucsal.as.scea.shared.persistence.Paging;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.transaction.annotation.Transactional;

/**
 * The filters and the pagination of the four listings (EST-05, RF020) against the real
 * PostgreSQL: text that contains, ignoring case, wildcards typed as plain text, combined filters
 * and stable pages. The database may already hold other rows, so every query is narrowed by the
 * distinctive text "zqx". Each test runs in a transaction rolled back at the end.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class AcademicSearchRepositoryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 11);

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

    private Institution universidade;
    private Institution faculdade;
    private AcademicCenter centerA;
    private AcademicCenter centerB;
    private AcademicCenter centerC;

    @BeforeEach
    void setUp() {
        universidade = institutions.saveAndFlush(new Institution("ZQX-U", "Zqx Universidade", "u@zqx.br",
                "7132038000", TODAY));
        faculdade = institutions.saveAndFlush(new Institution("ZQX-F", "Zqx Faculdade", "f@zqx.br",
                "7132038001", TODAY));
        faculdade.deactivate();
        institutions.saveAndFlush(faculdade);
        centerA = centers.saveAndFlush(new AcademicCenter(universidade, "Zqx A", "a@zqx.br", "7132038100", TODAY));
        centerB = centers.saveAndFlush(new AcademicCenter(universidade, "Zqx B", "b@zqx.br", "7132038101", TODAY));
        centerC = centers.saveAndFlush(new AcademicCenter(universidade, "Zqx C", "c@zqx.br", "7132038102", TODAY));
    }

    // ---------------------------------------------------------------- institutions

    @Test
    void institutionsFilterByNameAndAcronymContainingTheTextIgnoringCase() {
        assertThat(institutionAcronyms(institutions.findAll(InstitutionSpecifications.filter("ZQX UNIV", null, null),
                Paging.of(0, 20, "acronym")))).containsExactly("ZQX-U");
        assertThat(institutionAcronyms(institutions.findAll(InstitutionSpecifications.filter(null, "qx-f", null),
                Paging.of(0, 20, "acronym")))).containsExactly("ZQX-F");
    }

    @Test
    void institutionsFilterByStatusAndFiltersAddUp() {
        assertThat(institutionAcronyms(institutions.findAll(InstitutionSpecifications.filter("zqx", null, RegistrationStatus.INACTIVE),
                Paging.of(0, 20, "acronym")))).containsExactly("ZQX-F");
        assertThat(institutionAcronyms(institutions.findAll(InstitutionSpecifications.filter("zqx", "zqx-u", RegistrationStatus.ACTIVE),
                Paging.of(0, 20, "acronym")))).containsExactly("ZQX-U");
        assertThat(institutions.findAll(InstitutionSpecifications.filter("zqx", "zqx-f", RegistrationStatus.ACTIVE),
                Paging.of(0, 20, "acronym"))).isEmpty();
    }

    @Test
    void wildcardsTheUserTypesAreSearchedAsPlainText() {
        // "_" would match the space of "Zqx Universidade" and "%" would match anything if they were wildcards.
        assertThat(institutions.findAll(InstitutionSpecifications.filter("zqx_", null, null),
                Paging.of(0, 20, "acronym"))).isEmpty();
        assertThat(institutions.findAll(InstitutionSpecifications.filter("zqx%", null, null),
                Paging.of(0, 20, "acronym"))).isEmpty();
        assertThat(institutions.findAll(InstitutionSpecifications.filter("zqx\\", null, null),
                Paging.of(0, 20, "acronym"))).isEmpty();
    }

    @Test
    void anEmptyFilterReturnsEverythingAndTheTotalCountsAllPages() {
        Page<Institution> page = institutions.findAll(InstitutionSpecifications.filter(null, null, null),
                Paging.of(0, 1, "acronym"));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getTotalElements()).isGreaterThanOrEqualTo(2);
        // One item per page: as many pages as items.
        assertThat(page.getTotalPages()).isEqualTo((int) page.getTotalElements());
    }

    // ---------------------------------------------------------------- centers

    @Test
    void centersFilterByInstitutionAndNameAndPaginateWithoutRepeatingOrSkipping() {
        Page<AcademicCenter> first = centers.findAll(
                AcademicCenterSpecifications.filter("zqx", universidade.getId(), null), Paging.of(0, 2, "name"));
        Page<AcademicCenter> second = centers.findAll(
                AcademicCenterSpecifications.filter("zqx", universidade.getId(), null), Paging.of(1, 2, "name"));

        assertThat(names(first)).containsExactly("Zqx A", "Zqx B");
        assertThat(names(second)).containsExactly("Zqx C");
        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(centers.findAll(AcademicCenterSpecifications.filter("zqx", faculdade.getId(), null),
                Paging.of(0, 20, "name"))).isEmpty();
    }

    @Test
    void centersFilterByStatus() {
        centerB.deactivate();
        centers.saveAndFlush(centerB);

        assertThat(names(centers.findAll(
                AcademicCenterSpecifications.filter("zqx", universidade.getId(), RegistrationStatus.INACTIVE),
                Paging.of(0, 20, "name")))).containsExactly("Zqx B");
        assertThat(names(centers.findAll(
                AcademicCenterSpecifications.filter("zqx", universidade.getId(), RegistrationStatus.ACTIVE),
                Paging.of(0, 20, "name")))).containsExactly("Zqx A", "Zqx C");
    }

    // ---------------------------------------------------------------- courses

    @Test
    void coursesFilterByAcronymDescriptionAndCenter() {
        Shift shift = shifts.findAllByOrderByNameAsc().get(0);
        courses.saveAndFlush(new Course(centerA, "ZQXES", "Zqx Engenharia de Software", List.of(shift), TODAY));
        courses.saveAndFlush(new Course(centerB, "ZQXDI", "Zqx Direito", List.of(shift), TODAY));

        assertThat(courseAcronyms(courses.findAll(CourseSpecifications.filter("zqx", null, null, null),
                Paging.of(0, 20, "acronym")))).containsExactly("ZQXDI", "ZQXES");
        assertThat(courseAcronyms(courses.findAll(CourseSpecifications.filter(null, "X ENGENHARIA", null, null),
                Paging.of(0, 20, "acronym")))).containsExactly("ZQXES");
        assertThat(courseAcronyms(courses.findAll(CourseSpecifications.filter("zqx", null, centerB.getId(), null),
                Paging.of(0, 20, "acronym")))).containsExactly("ZQXDI");
    }

    // ---------------------------------------------------------------- professors

    @Test
    void professorsFilterByNameRegistrationNumberCenterAndStatus() {
        professors.saveAndFlush(new Professor("ZQX-1", "Zqx Ana Souza", "ana@zqx.br", "71999990001", centerA, TODAY));
        Professor bruno = professors.saveAndFlush(
                new Professor("ZQX-2", "Zqx Bruno Lima", "bruno@zqx.br", "71999990002", centerB, TODAY));
        bruno.deactivate("Afastamento", UUID.randomUUID(), Instant.parse("2026-10-11T12:00:00Z"));
        professors.saveAndFlush(bruno);

        assertThat(fullNames(professors.findAll(ProfessorSpecifications.filter("ZQX ANA SOUZA", null, null, null),
                Paging.of(0, 20, "fullName")))).containsExactly("Zqx Ana Souza");
        assertThat(fullNames(professors.findAll(ProfessorSpecifications.filter(null, "zqx-2", null, null),
                Paging.of(0, 20, "fullName")))).containsExactly("Zqx Bruno Lima");
        assertThat(fullNames(professors.findAll(ProfessorSpecifications.filter("zqx", null, centerA.getId(), null),
                Paging.of(0, 20, "fullName")))).containsExactly("Zqx Ana Souza");
        assertThat(fullNames(professors.findAll(
                ProfessorSpecifications.filter("zqx", null, null, RegistrationStatus.INACTIVE),
                Paging.of(0, 20, "fullName")))).containsExactly("Zqx Bruno Lima");
    }

    private static List<String> institutionAcronyms(Page<Institution> page) {
        return page.getContent().stream().map(Institution::getAcronym).toList();
    }

    private static List<String> courseAcronyms(Page<Course> page) {
        return page.getContent().stream().map(Course::getAcronym).toList();
    }

    private static List<String> names(Page<AcademicCenter> page) {
        return page.getContent().stream().map(AcademicCenter::getName).toList();
    }

    private static List<String> fullNames(Page<Professor> page) {
        return page.getContent().stream().map(Professor::getFullName).toList();
    }
}
