package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Report of the whole academic structure: every IES with its CAs and their courses (RF023).
 * Active and inactive records come with their status; of the positions, only who holds them now (D41).
 *
 * @param issuedBy administrator who issued the report (RN010)
 * @param issuedAt date and time of the issue (RN010)
 * @param institutions ordered by acronym
 */
public record AcademicStructureReport(ReportIssuer issuedBy, Instant issuedAt, List<ReportInstitution> institutions) {

    /**
     * @param rectorName current rector; {@code null} while none was appointed
     * @param proRectorates ordered by name
     * @param centers CAs of the IES, ordered by name
     */
    public record ReportInstitution(
            UUID id,
            String acronym,
            String name,
            String centralEmail,
            String centralPhone,
            LocalDate registeredAt,
            RegistrationStatus status,
            String rectorName,
            List<ReportProRectorate> proRectorates,
            List<ReportCenter> centers) {
    }

    /** @param proRectorName current pro-rector; {@code null} when the term has ended */
    public record ReportProRectorate(UUID id, String name, RegistrationStatus status, String proRectorName) {
    }

    /**
     * @param coordinatorName current coordinator; {@code null} while none was appointed (D19)
     * @param courses courses of the CA, ordered by acronym
     */
    public record ReportCenter(
            UUID id,
            String name,
            String centralEmail,
            String centralPhone,
            LocalDate registeredAt,
            RegistrationStatus status,
            String coordinatorName,
            List<ReportCourse> courses) {
    }

    /**
     * @param shifts names of the shifts offered, ordered by name
     * @param coordinatorName current coordinator; {@code null} while none was appointed (D19)
     */
    public record ReportCourse(
            UUID id,
            String acronym,
            String description,
            LocalDate registeredAt,
            RegistrationStatus status,
            List<String> shifts,
            String coordinatorName) {
    }
}
