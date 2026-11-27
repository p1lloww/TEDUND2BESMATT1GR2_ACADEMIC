package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.AcademicReportPdf;
import br.edu.ucsal.as.scea.academic.service.AcademicReportService;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicStructureReport;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorsReport;
import br.edu.ucsal.as.scea.academic.service.dto.ReportIssuer;
import br.edu.ucsal.as.scea.shared.security.WebSecurityTestConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AcademicReportController.class)
@Import(WebSecurityTestConfig.class)
class AcademicReportControllerTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000009");
    /** 01:30 UTC of the 14th is still the 13th in the application time zone (America/Bahia). */
    private static final Instant ISSUED_AT = Instant.parse("2026-10-14T01:30:00Z");
    private static final ReportIssuer ADMIN = new ReportIssuer(ACCOUNT_ID, null, "admin@ucsal.br");
    private static final LocalDate DAY = LocalDate.of(2026, 3, 2);
    private static final byte[] PDF = "%PDF-test".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AcademicReportService service;

    @MockitoBean
    private AcademicReportPdf pdf;

    @Test
    void administratorGetsTheStructureReportAsJson() throws Exception {
        when(service.academicStructureReport(ACCOUNT_ID)).thenReturn(structure());

        mvc.perform(get("/academic-reports/structure").with(account("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issuedBy.accountId").value(ACCOUNT_ID.toString()))
                .andExpect(jsonPath("$.issuedBy.email").value("admin@ucsal.br"))
                .andExpect(jsonPath("$.issuedBy.name").doesNotExist())
                .andExpect(jsonPath("$.issuedAt").value("2026-10-14T01:30:00Z"))
                .andExpect(jsonPath("$.institutions[0].acronym").value("UCSal"))
                .andExpect(jsonPath("$.institutions[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.institutions[0].rectorName").value("Reitora Atual"))
                .andExpect(jsonPath("$.institutions[0].centers[0].name").value("Escola de Engenharias"))
                .andExpect(jsonPath("$.institutions[0].centers[0].coordinatorName").value("Ana Souza"))
                .andExpect(jsonPath("$.institutions[0].centers[0].courses[0].acronym").value("ES"))
                .andExpect(jsonPath("$.institutions[0].centers[0].courses[0].registeredAt").value("2026-03-02"))
                .andExpect(jsonPath("$.institutions[0].centers[0].courses[0].shifts[0]").value("Noturno"));
    }

    @Test
    void administratorGetsTheProfessorsReportAsJson() throws Exception {
        when(service.professorsReport(ACCOUNT_ID)).thenReturn(professors());

        mvc.perform(get("/academic-reports/professors").with(account("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issuedBy.email").value("admin@ucsal.br"))
                .andExpect(jsonPath("$.totalProfessors").value(1))
                .andExpect(jsonPath("$.institutions[0].centers[0].name").value("Escola de Engenharias"))
                .andExpect(jsonPath("$.institutions[0].centers[0].professors[0].fullName").value("Ana Souza"))
                .andExpect(jsonPath("$.institutions[0].centers[0].professors[0].registrationNumber").value("M-1"))
                .andExpect(jsonPath("$.institutions[0].centers[0].professors[0].status").value("ACTIVE"));
    }

    @Test
    void structureReportIsExportedAsPdfNamedWithTheDayOfTheIssue() throws Exception {
        AcademicStructureReport report = structure();
        when(service.academicStructureReport(ACCOUNT_ID)).thenReturn(report);
        when(pdf.render(report)).thenReturn(PDF);

        mvc.perform(get("/academic-reports/structure.pdf").with(account("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"relatorio-estrutura-academica-2026-10-13.pdf\""))
                .andExpect(content().bytes(PDF));
    }

    @Test
    void professorsReportIsExportedAsPdfNamedWithTheDayOfTheIssue() throws Exception {
        ProfessorsReport report = professors();
        when(service.professorsReport(ACCOUNT_ID)).thenReturn(report);
        when(pdf.render(report)).thenReturn(PDF);

        mvc.perform(get("/academic-reports/professors.pdf").with(account("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"relatorio-cadastro-docente-2026-10-13.pdf\""))
                .andExpect(content().bytes(PDF));
    }

    @Test
    void onlyTheAdministratorIssuesTheReports() throws Exception {
        for (String path : List.of("/academic-reports/structure", "/academic-reports/structure.pdf",
                "/academic-reports/professors", "/academic-reports/professors.pdf")) {
            mvc.perform(get(path).with(account("COLLABORATOR"))).andExpect(status().isForbidden());
            mvc.perform(get(path).with(account("USER"))).andExpect(status().isForbidden());
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(service, pdf);
    }

    private static AcademicStructureReport structure() {
        return new AcademicStructureReport(ADMIN, ISSUED_AT, List.of(
                new AcademicStructureReport.ReportInstitution(UUID.randomUUID(), "UCSal",
                        "Universidade Católica do Salvador", "contato@ucsal.br", "7132038000", DAY,
                        RegistrationStatus.ACTIVE, "Reitora Atual", List.of(),
                        List.of(new AcademicStructureReport.ReportCenter(UUID.randomUUID(), "Escola de Engenharias",
                                "eng@ucsal.br", "7132038100", DAY, RegistrationStatus.ACTIVE, "Ana Souza",
                                List.of(new AcademicStructureReport.ReportCourse(UUID.randomUUID(), "ES",
                                        "Engenharia de Software", DAY, RegistrationStatus.ACTIVE,
                                        List.of("Noturno"), null)))))));
    }

    private static ProfessorsReport professors() {
        return new ProfessorsReport(ADMIN, ISSUED_AT, 1, List.of(
                new ProfessorsReport.ReportInstitution(UUID.randomUUID(), "UCSal",
                        "Universidade Católica do Salvador",
                        List.of(new ProfessorsReport.ReportCenter(UUID.randomUUID(), "Escola de Engenharias",
                                RegistrationStatus.ACTIVE,
                                List.of(new ProfessorsReport.ReportProfessor(UUID.randomUUID(), "M-1", "Ana Souza",
                                        "ana@ucsal.br", "71988880001", DAY, RegistrationStatus.ACTIVE)))))));
    }

    private static RequestPostProcessor account(String role) {
        return jwt().jwt(token -> token.subject(ACCOUNT_ID.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
