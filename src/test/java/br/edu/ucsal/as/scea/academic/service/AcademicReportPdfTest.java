package br.edu.ucsal.as.scea.academic.service;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicStructureReport;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicStructureReport.ReportCourse;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicStructureReport.ReportProRectorate;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorsReport;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorsReport.ReportProfessor;
import br.edu.ucsal.as.scea.academic.service.dto.ReportIssuer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class AcademicReportPdfTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 2);
    /** 21:30 UTC is 18:30 in the application time zone (America/Bahia). */
    private static final Instant ISSUED_AT = Instant.parse("2026-10-13T21:30:00Z");
    private static final ReportIssuer ADMIN = new ReportIssuer(UUID.randomUUID(), null, "admin@ucsal.br");

    private final AcademicReportPdf pdf = new AcademicReportPdf();

    @Test
    void structureReportShowsTheInstitutionsCentersCoursesAndTheirLinks() throws Exception {
        byte[] bytes = pdf.render(structure(ADMIN, "Engenharia de Software"));

        assertThat(bytes).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));
        assertThat(text(bytes)).contains("Relatório da estrutura acadêmica",
                "IES: UCSal - Universidade Católica do Salvador | cadastro ativo",
                "Reitor: Reitora Atual", "Pró-reitoria: Pesquisa | Pró-reitor: não informado | cadastro inativo",
                "Centro Acadêmico: Escola de Engenharias | cadastro ativo", "Coordenador: Ana Souza",
                "Curso: ES - Engenharia de Software | cadastro inativo", "Turnos: Matutino, Noturno",
                "Cadastrado em 02/03/2026", "Nenhum curso vinculado.", "Nenhum Centro Acadêmico vinculado.");
    }

    @Test
    void everyReportShowsWhoIssuedItAndWhenInTheApplicationTimeZone() throws Exception {
        ReportIssuer professor = new ReportIssuer(UUID.randomUUID(), "Ana Souza", "ana@ucsal.br");

        assertThat(text(pdf.render(structure(ADMIN, "Engenharia de Software"))))
                .contains("Emitido por: admin@ucsal.br", "Emitido em: 13/10/2026 às 18:30");
        assertThat(text(pdf.render(professors(professor, 2))))
                .contains("Emitido por: Ana Souza (ana@ucsal.br)", "Emitido em: 13/10/2026 às 18:30");
    }

    @Test
    void professorsReportShowsEachProfessorUnderItsCenter() throws Exception {
        String text = text(pdf.render(professors(ADMIN, 2)));

        assertThat(text).contains("Relatório do cadastro docente", "Docentes cadastrados: 2",
                "IES: UCSal - Universidade Católica do Salvador", "Centro Acadêmico: Escola de Engenharias",
                "Docente 1 | Matrícula M-1 | cadastro ativo", "Docente 2 | Matrícula M-2 | cadastro inativo",
                "E-mail: docente1@ucsal.br | Telefone: 71988880001");
        assertThat(text).doesNotContain("ACTIVE", "INACTIVE");
    }

    @Test
    void emptyReportsSayThatNothingWasRegistered() throws Exception {
        assertThat(text(pdf.render(new AcademicStructureReport(ADMIN, ISSUED_AT, List.of()))))
                .contains("Nenhuma IES cadastrada.", "Emitido por: admin@ucsal.br");
        assertThat(text(pdf.render(new ProfessorsReport(ADMIN, ISSUED_AT, 0, List.of()))))
                .contains("Nenhum docente cadastrado.", "Docentes cadastrados: 0");
    }

    @Test
    void aLongReportGoesOnToOtherPages() throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf.render(professors(ADMIN, 150)))) {
            assertThat(document.getNumberOfPages()).isGreaterThan(1);
            assertThat(new PDFTextStripper().getText(document)).contains("Docente 150");
        }
    }

    @Test
    void aTabInARegisteredTextDoesNotFailTheReport() throws Exception {
        assertThat(text(pdf.render(structure(ADMIN, "Engenharia\tde Software")))).contains("Engenharia de Software");
    }

    private static AcademicStructureReport structure(ReportIssuer issuer, String courseDescription) {
        ReportCourse course = new ReportCourse(UUID.randomUUID(), "ES", courseDescription, DAY,
                RegistrationStatus.INACTIVE, List.of("Matutino", "Noturno"), null);
        return new AcademicStructureReport(issuer, ISSUED_AT, List.of(
                new AcademicStructureReport.ReportInstitution(UUID.randomUUID(), "UCSal",
                        "Universidade Católica do Salvador", "contato@ucsal.br", "7132038000", DAY,
                        RegistrationStatus.ACTIVE, "Reitora Atual",
                        List.of(new ReportProRectorate(UUID.randomUUID(), "Pesquisa", RegistrationStatus.INACTIVE,
                                null)),
                        List.of(new AcademicStructureReport.ReportCenter(UUID.randomUUID(), "Escola de Engenharias",
                                        "eng@ucsal.br", "7132038100", DAY, RegistrationStatus.ACTIVE, "Ana Souza",
                                        List.of(course)),
                                new AcademicStructureReport.ReportCenter(UUID.randomUUID(), "Artes",
                                        "artes@ucsal.br", "7132038200", DAY, RegistrationStatus.ACTIVE, null,
                                        List.of()))),
                new AcademicStructureReport.ReportInstitution(UUID.randomUUID(), "ABC", "IES sem centros",
                        "abc@abc.br", "7130000000", DAY, RegistrationStatus.ACTIVE, null, List.of(), List.of())));
    }

    private static ProfessorsReport professors(ReportIssuer issuer, int count) {
        List<ReportProfessor> professors = IntStream.rangeClosed(1, count)
                .mapToObj(number -> new ReportProfessor(UUID.randomUUID(), "M-" + number, "Docente " + number,
                        "docente" + number + "@ucsal.br", "7198888000" + number, DAY,
                        number % 2 == 0 ? RegistrationStatus.INACTIVE : RegistrationStatus.ACTIVE))
                .toList();
        return new ProfessorsReport(issuer, ISSUED_AT, count, List.of(
                new ProfessorsReport.ReportInstitution(UUID.randomUUID(), "UCSal",
                        "Universidade Católica do Salvador",
                        List.of(new ProfessorsReport.ReportCenter(UUID.randomUUID(), "Escola de Engenharias",
                                RegistrationStatus.ACTIVE, professors)))));
    }

    private static String text(byte[] bytes) throws Exception {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            return new PDFTextStripper().getText(document);
        }
    }
}
