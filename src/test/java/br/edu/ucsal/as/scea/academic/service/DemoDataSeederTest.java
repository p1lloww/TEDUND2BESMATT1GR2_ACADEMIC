package br.edu.ucsal.as.scea.academic.service;

import static org.assertj.core.api.Assertions.assertThat;

import br.edu.ucsal.as.scea.TestcontainersConfiguration;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterSpecifications;
import br.edu.ucsal.as.scea.academic.persistence.Course;
import br.edu.ucsal.as.scea.academic.persistence.CourseRepository;
import br.edu.ucsal.as.scea.academic.persistence.CourseSpecifications;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionRepository;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.persistence.Shift;
import br.edu.ucsal.as.scea.academic.persistence.ShiftRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

/**
 * The demonstration data (EST-06, D06) against the real PostgreSQL. The seeder is built by hand
 * because only the {@code demo} profile creates it, and the test must not leave the data behind:
 * it runs in a transaction rolled back at the end.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class DemoDataSeederTest {

    @Autowired
    private InstitutionService institutionService;
    @Autowired
    private AcademicCenterService centerService;
    @Autowired
    private CourseService courseService;
    @Autowired
    private InstitutionRepository institutions;
    @Autowired
    private AcademicCenterRepository centers;
    @Autowired
    private CourseRepository courses;
    @Autowired
    private ShiftRepository shifts;

    private DemoDataSeeder seeder() {
        return new DemoDataSeeder(institutionService, centerService, courseService, institutions, centers, courses, shifts);
    }

    @Test
    void seedsThePartOfTheScenarioExactlyAsTheEnunciadoWritesIt() {
        seeder().run(new DefaultApplicationArguments());

        assertThat(institutions.findAll()).extracting(Institution::getAcronym)
                .contains("UCSAL", "UCB")
                .doesNotContain("PUC-Rio", "PUC-SP");

        Institution ucsal = institutions.findAll().stream()
                .filter(institution -> institution.getAcronym().equals("UCSAL")).findFirst().orElseThrow();
        assertThat(ucsal.getName()).isEqualTo("Universidade Católica do Salvador");
        assertThat(ucsal.getStatus()).isEqualTo(RegistrationStatus.ACTIVE);

        List<AcademicCenter> ucsalCenters = centers.findAll(AcademicCenterSpecifications.filter(null, ucsal.getId(), null));
        assertThat(ucsalCenters).extracting(AcademicCenter::getName)
                .contains(DemoDataSeeder.CEDU, DemoDataSeeder.CCET, DemoDataSeeder.CCNS)
                .noneMatch(name -> name.contains("CHUM") || name.contains("CCSA"));

        // "Direito vinculado ao CCET" (D06).
        AcademicCenter ccet = ucsalCenters.stream().filter(center -> center.getName().equals(DemoDataSeeder.CCET))
                .findFirst().orElseThrow();
        List<Course> ccetCourses = courses.findAll(CourseSpecifications.filter(null, null, ccet.getId(), null));
        assertThat(ccetCourses).extracting(Course::getDescription)
                .containsExactlyInAnyOrder("Bacharelado em Engenharia de Software", "Direito",
                        "Tecnológico em Análise e Desenvolvimento de Sistemas");
        assertThat(ccetCourses).allSatisfy(course -> {
            assertThat(course.getStatus()).isEqualTo(RegistrationStatus.ACTIVE);
            assertThat(course.getShifts()).extracting(Shift::getName).isNotEmpty();
        });
    }

    @Test
    void runningTwiceDoesNotDuplicateNorFail() {
        seeder().run(new DefaultApplicationArguments());
        long institutionsAfterFirst = institutions.count();
        long centersAfterFirst = centers.count();
        long coursesAfterFirst = courses.count();

        seeder().run(new DefaultApplicationArguments());

        assertThat(institutions.count()).isEqualTo(institutionsAfterFirst);
        assertThat(centers.count()).isEqualTo(centersAfterFirst);
        assertThat(courses.count()).isEqualTo(coursesAfterFirst);
    }
}
