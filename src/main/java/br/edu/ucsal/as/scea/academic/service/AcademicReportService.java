package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.academic.persistence.AcademicCenter;
import br.edu.ucsal.as.scea.academic.persistence.AcademicCenterRepository;
import br.edu.ucsal.as.scea.academic.persistence.Course;
import br.edu.ucsal.as.scea.academic.persistence.CourseRepository;
import br.edu.ucsal.as.scea.academic.persistence.Institution;
import br.edu.ucsal.as.scea.academic.persistence.InstitutionRepository;
import br.edu.ucsal.as.scea.academic.persistence.ProRectorate;
import br.edu.ucsal.as.scea.academic.persistence.ProRectorateAppointment;
import br.edu.ucsal.as.scea.academic.persistence.Professor;
import br.edu.ucsal.as.scea.academic.persistence.ProfessorRepository;
import br.edu.ucsal.as.scea.academic.persistence.Rector;
import br.edu.ucsal.as.scea.academic.persistence.Shift;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicStructureReport;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorsReport;
import br.edu.ucsal.as.scea.academic.service.dto.ReportIssuer;
import br.edu.ucsal.as.scea.identity.api.AccountsApi;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reports of the administrator: the academic structure (RF023) and the registered professors
 * (RF024). Both carry who issued them and when (RN010) and are read-only; the same data goes to the
 * screen as JSON and to {@link AcademicReportPdf} (RNF006, D08).
 *
 * <p>Nothing is filtered: active and inactive records come with their status, and of the positions
 * only the current holder (D41). Each table is read once and the tree is put together in memory.
 */
@Service
public class AcademicReportService {

    private static final Comparator<String> TEXT = String.CASE_INSENSITIVE_ORDER;

    private final InstitutionRepository institutions;
    private final AcademicCenterRepository centers;
    private final CourseRepository courses;
    private final ProfessorRepository professors;
    private final AccountsApi accounts;
    private final Clock clock;

    public AcademicReportService(InstitutionRepository institutions, AcademicCenterRepository centers,
                                 CourseRepository courses, ProfessorRepository professors, AccountsApi accounts,
                                 Clock clock) {
        this.institutions = institutions;
        this.centers = centers;
        this.courses = courses;
        this.professors = professors;
        this.accounts = accounts;
        this.clock = clock;
    }

    /** Every IES with its rector and pro-rectorates, its CAs and the courses of each CA (RF023). */
    @Transactional(readOnly = true)
    public AcademicStructureReport academicStructureReport(UUID adminAccountId) {
        // Read first: the coordinators below are professors, already loaded here in one query.
        Map<UUID, Professor> professorsById = professors.findAll().stream()
                .collect(Collectors.toMap(Professor::getId, Function.identity()));
        Map<UUID, List<Course>> coursesByCenter = courses.findAll().stream()
                .sorted(Comparator.comparing(Course::getAcronym, TEXT))
                .collect(Collectors.groupingBy(course -> course.getCenter().getId()));
        Map<UUID, List<AcademicCenter>> centersByInstitution = centers.findAll().stream()
                .sorted(Comparator.comparing(AcademicCenter::getName, TEXT))
                .collect(Collectors.groupingBy(center -> center.getInstitution().getId()));

        List<AcademicStructureReport.ReportInstitution> tree = institutions.findAll().stream()
                .sorted(Comparator.comparing(Institution::getAcronym, TEXT))
                .map(institution -> new AcademicStructureReport.ReportInstitution(
                        institution.getId(), institution.getAcronym(), institution.getName(),
                        institution.getCentralEmail(), institution.getCentralPhone(),
                        institution.getRegisteredAt(), institution.getStatus(),
                        institution.currentRector().map(Rector::getName).orElse(null),
                        institution.getProRectorates().stream()
                                .sorted(Comparator.comparing(ProRectorate::getName, TEXT))
                                .map(AcademicReportService::proRectorate)
                                .toList(),
                        centersByInstitution.getOrDefault(institution.getId(), List.of()).stream()
                                .map(center -> center(center,
                                        coursesByCenter.getOrDefault(center.getId(), List.of()), professorsById))
                                .toList()))
                .toList();
        return new AcademicStructureReport(issuer(adminAccountId), now(), tree);
    }

    /** Every professor under its CA, and the CA under its IES (RF024). */
    @Transactional(readOnly = true)
    public ProfessorsReport professorsReport(UUID adminAccountId) {
        List<Professor> all = professors.findAll();
        Map<UUID, List<Professor>> professorsByCenter = all.stream()
                .sorted(Comparator.comparing(Professor::getFullName, TEXT)
                        .thenComparing(Professor::getRegistrationNumber))
                .collect(Collectors.groupingBy(professor -> professor.getCenter().getId()));
        Map<UUID, List<AcademicCenter>> centersByInstitution = centers.findAll().stream()
                .filter(center -> professorsByCenter.containsKey(center.getId()))
                .sorted(Comparator.comparing(AcademicCenter::getName, TEXT))
                .collect(Collectors.groupingBy(center -> center.getInstitution().getId()));

        List<ProfessorsReport.ReportInstitution> tree = institutions.findAll().stream()
                .filter(institution -> centersByInstitution.containsKey(institution.getId()))
                .sorted(Comparator.comparing(Institution::getAcronym, TEXT))
                .map(institution -> new ProfessorsReport.ReportInstitution(
                        institution.getId(), institution.getAcronym(), institution.getName(),
                        centersByInstitution.get(institution.getId()).stream()
                                .map(center -> new ProfessorsReport.ReportCenter(
                                        center.getId(), center.getName(), center.getStatus(),
                                        professorsByCenter.get(center.getId()).stream()
                                                .map(AcademicReportService::professor)
                                                .toList()))
                                .toList()))
                .toList();
        return new ProfessorsReport(issuer(adminAccountId), now(), all.size(), tree);
    }

    /**
     * Who issued the report (RN010, D41): the login e-mail, which every account has, and the name
     * when the administrator is also a professor. The initial administrator has no professor (D15).
     */
    private ReportIssuer issuer(UUID adminAccountId) {
        String email = accounts.findLoginEmail(adminAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Conta do administrador não encontrada."));
        String name = accounts.findProfessorId(adminAccountId)
                .flatMap(professors::findById)
                .map(Professor::getFullName)
                .orElse(null);
        return new ReportIssuer(adminAccountId, name, email);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    private static AcademicStructureReport.ReportProRectorate proRectorate(ProRectorate proRectorate) {
        return new AcademicStructureReport.ReportProRectorate(proRectorate.getId(), proRectorate.getName(),
                proRectorate.getStatus(),
                proRectorate.currentAppointment().map(ProRectorateAppointment::getProRectorName).orElse(null));
    }

    private static AcademicStructureReport.ReportCenter center(AcademicCenter center, List<Course> courses,
                                                               Map<UUID, Professor> professorsById) {
        return new AcademicStructureReport.ReportCenter(center.getId(), center.getName(),
                center.getCentralEmail(), center.getCentralPhone(), center.getRegisteredAt(), center.getStatus(),
                center.currentCoordinator()
                        .map(coordinator -> name(coordinator.getProfessor(), professorsById)).orElse(null),
                courses.stream().map(course -> course(course, professorsById)).toList());
    }

    private static AcademicStructureReport.ReportCourse course(Course course, Map<UUID, Professor> professorsById) {
        return new AcademicStructureReport.ReportCourse(course.getId(), course.getAcronym(),
                course.getDescription(), course.getRegisteredAt(), course.getStatus(),
                course.getShifts().stream().map(Shift::getName).sorted(TEXT).toList(),
                course.currentCoordinator()
                        .map(coordinator -> name(coordinator.getProfessor(), professorsById)).orElse(null));
    }

    /** The name from the professors already read, so a lazy coordinator costs no query of its own. */
    private static String name(Professor coordinator, Map<UUID, Professor> professorsById) {
        return Objects.requireNonNullElse(professorsById.get(coordinator.getId()), coordinator).getFullName();
    }

    private static ProfessorsReport.ReportProfessor professor(Professor professor) {
        return new ProfessorsReport.ReportProfessor(professor.getId(), professor.getRegistrationNumber(),
                professor.getFullName(), professor.getEmail(), professor.getPhone(), professor.getRegisteredAt(),
                professor.getStatus());
    }
}
