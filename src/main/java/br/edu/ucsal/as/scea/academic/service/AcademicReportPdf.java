package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicStructureReport;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorsReport;
import br.edu.ucsal.as.scea.academic.service.dto.ReportIssuer;
import br.edu.ucsal.as.scea.shared.pdf.PdfTextWriter;
import br.edu.ucsal.as.scea.shared.time.ClockConfig;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;

/** PDF of the administrator reports, with the same content as the JSON (RF023, RF024, RNF006, D08). */
@Component
public class AcademicReportPdf {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm").withZone(ClockConfig.ZONE);
    /** Shown where a position has no current holder. */
    private static final String NONE = "não informado";

    public byte[] render(AcademicStructureReport report) {
        return document(writer -> {
            header(writer, "Relatório da estrutura acadêmica", report.issuedBy(), report.issuedAt());
            if (report.institutions().isEmpty()) {
                writer.gap();
                writer.line("Nenhuma IES cadastrada.", 9, false);
            }
            for (AcademicStructureReport.ReportInstitution institution : report.institutions()) {
                writer.gap();
                writer.line("IES: " + institution.acronym() + " - " + institution.name()
                        + " | " + label(institution.status()), 12, true);
                writer.line("E-mail: " + institution.centralEmail() + " | Telefone: " + institution.centralPhone()
                        + " | Cadastrada em " + DATE.format(institution.registeredAt()), 9, false);
                writer.line("Reitor: " + present(institution.rectorName()), 9, false);
                for (AcademicStructureReport.ReportProRectorate proRectorate : institution.proRectorates()) {
                    writer.line("Pró-reitoria: " + proRectorate.name() + " | Pró-reitor: "
                            + present(proRectorate.proRectorName()) + " | " + label(proRectorate.status()), 9, false);
                }
                if (institution.centers().isEmpty()) {
                    writer.line("Nenhum Centro Acadêmico vinculado.", 9, false);
                }
                for (AcademicStructureReport.ReportCenter center : institution.centers()) {
                    writer.gap();
                    writer.line("Centro Acadêmico: " + center.name() + " | " + label(center.status()), 10, true);
                    writer.line("E-mail: " + center.centralEmail() + " | Telefone: " + center.centralPhone()
                            + " | Cadastrado em " + DATE.format(center.registeredAt()), 9, false);
                    writer.line("Coordenador: " + present(center.coordinatorName()), 9, false);
                    if (center.courses().isEmpty()) {
                        writer.line("Nenhum curso vinculado.", 9, false);
                    }
                    for (AcademicStructureReport.ReportCourse course : center.courses()) {
                        writer.line("Curso: " + course.acronym() + " - " + course.description()
                                + " | " + label(course.status()), 9, true);
                        writer.line("Turnos: " + String.join(", ", course.shifts()) + " | Coordenador: "
                                + present(course.coordinatorName()) + " | Cadastrado em "
                                + DATE.format(course.registeredAt()), 9, false);
                    }
                }
            }
        });
    }

    public byte[] render(ProfessorsReport report) {
        return document(writer -> {
            header(writer, "Relatório do cadastro docente", report.issuedBy(), report.issuedAt());
            writer.line("Docentes cadastrados: " + report.totalProfessors(), 10, false);
            if (report.institutions().isEmpty()) {
                writer.gap();
                writer.line("Nenhum docente cadastrado.", 9, false);
            }
            for (ProfessorsReport.ReportInstitution institution : report.institutions()) {
                writer.gap();
                writer.line("IES: " + institution.acronym() + " - " + institution.name(), 12, true);
                for (ProfessorsReport.ReportCenter center : institution.centers()) {
                    writer.gap();
                    writer.line("Centro Acadêmico: " + center.name() + " | " + label(center.status()), 10, true);
                    for (ProfessorsReport.ReportProfessor professor : center.professors()) {
                        writer.line(professor.fullName() + " | Matrícula " + professor.registrationNumber()
                                + " | " + label(professor.status()), 9, true);
                        writer.line("E-mail: " + professor.email() + " | Telefone: " + professor.phone()
                                + " | Cadastrado em " + DATE.format(professor.registeredAt()), 9, false);
                    }
                }
            }
        });
    }

    /** Title and who issued the report and when (RN010). */
    private static void header(PdfTextWriter writer, String title, ReportIssuer issuer, Instant issuedAt)
            throws IOException {
        writer.line(title, 16, true);
        writer.line("Emitido por: " + (issuer.name() == null
                ? issuer.email() : issuer.name() + " (" + issuer.email() + ")"), 10, false);
        writer.line("Emitido em: " + DATE_TIME.format(issuedAt), 10, false);
    }

    private static byte[] document(Content content) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            try (PdfTextWriter writer = new PdfTextWriter(document)) {
                content.write(writer);
            }
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Não foi possível gerar o relatório em PDF.", exception);
        }
    }

    private static String present(String value) {
        return value == null || value.isBlank() ? NONE : value;
    }

    /** Names shown to the user are in Portuguese (RNF003); the enum constants are English (D20). */
    private static String label(RegistrationStatus status) {
        return switch (status) {
            case ACTIVE -> "cadastro ativo";
            case INACTIVE -> "cadastro inativo";
        };
    }

    @FunctionalInterface
    private interface Content {
        void write(PdfTextWriter writer) throws IOException;
    }
}
