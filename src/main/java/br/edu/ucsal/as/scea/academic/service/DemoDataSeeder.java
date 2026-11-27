package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterSpecifications;
import br.edu.ucsal.as.scea.academic.persistence.CourseRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionRepository;
import br.edu.ucsal.as.scea.academic.persistence.Shift;
import br.edu.ucsal.as.scea.academic.persistence.ShiftRepository;
import br.edu.ucsal.as.scea.academic.service.dto.CreateAcademicCenterRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateCourseRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateInstitutionRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Demonstration data of the scenario (EST-06, D06): part of the IES, CAs and courses of the
 * enunciado, registered exactly as written there (e.g. Direito linked to the CCET). Only the
 * {@code demo} profile runs it ({@code SPRING_PROFILES_ACTIVE=demo}); it is not a schema migration,
 * so production never gets it.
 *
 * <p>The rest of the scenario is left out on purpose, to be registered live in the presentation:
 * see {@code docs/DADOS_DE_DEMONSTRACAO.md}. Everything goes through the services, so the rules
 * (RN001 to RN008, unique names) and the audit log apply as in the API. Idempotent: what already
 * exists is skipped, so it can run on every startup. The contacts (e-mail and phone) are
 * fictitious: the enunciado gives only names.
 */
@Component
@Profile("demo")
class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    static final String UCSAL = "UCSAL";
    static final String UCB = "UCB";
    static final String CEDU = "Escola de Educação (CEDU)";
    static final String CCET = "Escola de Engenharias e Ciências Tecnológicas (CCET)";
    static final String CCNS = "Escola de Ciências Naturais e da Saúde (CCNS)";

    /**
     * The demonstration load runs at startup, with no logged-in user, so its audit records have no
     * author (RF021). Everything registered through the API carries the administrator (EST-12).
     */
    private static final UUID NO_USER = null;

    private static final String MORNING = "Matutino";
    private static final String NIGHT = "Noturno";

    private record InstitutionSeed(String acronym, String name, String email, String phone) {
    }

    private record CenterSeed(String institution, String name, String email, String phone) {
    }

    private record CourseSeed(String center, String acronym, String description, List<String> shifts) {
    }

    // Seeded IES. Left for the live registration: PUC-Rio and PUC-SP.
    private static final List<InstitutionSeed> INSTITUTIONS = List.of(
            new InstitutionSeed(UCSAL, "Universidade Católica do Salvador", "central@ucsal.demo.scea.local", "7130000001"),
            new InstitutionSeed(UCB, "Universidade Católica de Brasília", "central@ucb.demo.scea.local", "6130000001"));

    // Seeded CAs, all of the UCSAL. Left for the live registration: CHUM and CCSA (UCSAL), CTC and CTCH (PUC-Rio).
    private static final List<CenterSeed> CENTERS = List.of(
            new CenterSeed(UCSAL, CEDU, "cedu@ucsal.demo.scea.local", "7130000011"),
            new CenterSeed(UCSAL, CCET, "ccet@ucsal.demo.scea.local", "7130000012"),
            new CenterSeed(UCSAL, CCNS, "ccns@ucsal.demo.scea.local", "7130000013"));

    // Seeded courses, all of the CCET. Left for the live registration: the ones of the CTC.
    private static final List<CourseSeed> COURSES = List.of(
            new CourseSeed(CCET, "ES", "Bacharelado em Engenharia de Software", List.of(MORNING, NIGHT)),
            new CourseSeed(CCET, "DIR", "Direito", List.of(MORNING, NIGHT)),
            new CourseSeed(CCET, "ADS", "Tecnológico em Análise e Desenvolvimento de Sistemas", List.of(NIGHT)));

    private final InstitutionService institutionService;
    private final AcademicCenterService centerService;
    private final CourseService courseService;
    private final InstitutionRepository institutions;
    private final AcademicCenterRepository centers;
    private final CourseRepository courses;
    private final ShiftRepository shifts;

    DemoDataSeeder(InstitutionService institutionService, AcademicCenterService centerService,
                   CourseService courseService, InstitutionRepository institutions,
                   AcademicCenterRepository centers, CourseRepository courses, ShiftRepository shifts) {
        this.institutionService = institutionService;
        this.centerService = centerService;
        this.courseService = courseService;
        this.institutions = institutions;
        this.centers = centers;
        this.courses = courses;
        this.shifts = shifts;
    }

    @Override
    public void run(ApplicationArguments args) {
        int created = 0;

        Map<String, UUID> institutionIds = institutions.findAll().stream()
                .collect(Collectors.toMap(Institution::getAcronym, Institution::getId, (first, second) -> first, HashMap::new));
        for (InstitutionSeed seed : INSTITUTIONS) {
            if (!institutionIds.containsKey(seed.acronym())) {
                institutionIds.put(seed.acronym(), institutionService.create(NO_USER, new CreateInstitutionRequest(
                        seed.acronym(), seed.name(), seed.email(), seed.phone(), null)).id());
                created++;
            }
        }

        Map<String, UUID> centerIds = new HashMap<>();
        for (CenterSeed seed : CENTERS) {
            UUID institutionId = institutionIds.get(seed.institution());
            UUID centerId = centers.findAll(AcademicCenterSpecifications.filter(null, institutionId, null)).stream()
                    .filter(center -> center.getName().equalsIgnoreCase(seed.name()))
                    .map(AcademicCenter::getId).findFirst().orElse(null);
            if (centerId == null) {
                centerId = centerService.create(NO_USER, new CreateAcademicCenterRequest(
                        institutionId, seed.name(), seed.email(), seed.phone())).id();
                created++;
            }
            centerIds.put(seed.name(), centerId);
        }

        Map<String, UUID> shiftIds = shifts.findAllByOrderByNameAsc().stream()
                .collect(Collectors.toMap(Shift::getName, Shift::getId));
        for (CourseSeed seed : COURSES) {
            UUID centerId = centerIds.get(seed.center());
            boolean exists = courses.existsByCenterIdAndAcronymIgnoreCase(centerId, seed.acronym());
            if (!exists) {
                Set<UUID> ids = seed.shifts().stream().map(shiftIds::get).collect(Collectors.toCollection(LinkedHashSet::new));
                courseService.create(NO_USER, new CreateCourseRequest(centerId, seed.acronym(), seed.description(), ids));
                created++;
            }
        }

        log.info("Demonstration data: {} record(s) created, the rest already existed", created);
    }
}
