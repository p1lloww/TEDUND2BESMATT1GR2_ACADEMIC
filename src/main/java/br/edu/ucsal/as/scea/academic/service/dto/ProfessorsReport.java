package br.edu.ucsal.as.scea.academic.service.dto;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Report of the registered professors, each one under the CA it belongs to (RF024). Active and
 * inactive professors come with their status (D41).
 *
 * @param issuedBy administrator who issued the report (RN010)
 * @param issuedAt date and time of the issue (RN010)
 * @param totalProfessors number of professors in the report
 * @param institutions IES that have at least one professor, ordered by acronym
 */
public record ProfessorsReport(ReportIssuer issuedBy, Instant issuedAt, int totalProfessors,
                               List<ReportInstitution> institutions) {

    /** @param centers CAs of the IES that have at least one professor, ordered by name */
    public record ReportInstitution(UUID id, String acronym, String name, List<ReportCenter> centers) {
    }

    /** @param professors professors of the CA, ordered by name */
    public record ReportCenter(UUID id, String name, RegistrationStatus status, List<ReportProfessor> professors) {
    }

    public record ReportProfessor(
            UUID id,
            String registrationNumber,
            String fullName,
            String email,
            String phone,
            LocalDate registeredAt,
            RegistrationStatus status) {
    }
}
