package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.service.AcademicReportPdf;
import br.edu.ucsal.as.scea.academic.service.AcademicReportService;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicStructureReport;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorsReport;
import br.edu.ucsal.as.scea.shared.security.AccessProfiles;
import br.edu.ucsal.as.scea.shared.time.ClockConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Reports of the administrator, on screen and as PDF (EST-09, RF023, RF024, RNF006).
 *
 * <p>Only translates HTTP to the service call (RNF022). Who issued the report comes from the
 * logged-in account (RN010), never from a parameter.
 */
@RestController
@PreAuthorize(AccessProfiles.ADMIN)
@RequestMapping("/academic-reports")
@Tag(name = "Relatórios do administrador",
        description = "Estrutura acadêmica e cadastro docente, com o responsável e a data e hora de emissão")
public class AcademicReportController {

    private final AcademicReportService service;
    private final AcademicReportPdf pdf;

    public AcademicReportController(AcademicReportService service, AcademicReportPdf pdf) {
        this.service = service;
        this.pdf = pdf;
    }

    @GetMapping("/structure")
    @Operation(summary = "Exibe as IES, seus Centros Acadêmicos e os cursos de cada CA, com os vínculos vigentes")
    public AcademicStructureReport structure(@AuthenticationPrincipal Jwt token) {
        return service.academicStructureReport(accountId(token));
    }

    @GetMapping(value = "/structure.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Exporta em PDF o relatório da estrutura acadêmica")
    public ResponseEntity<byte[]> structurePdf(@AuthenticationPrincipal Jwt token) {
        AcademicStructureReport report = service.academicStructureReport(accountId(token));
        return pdf("relatorio-estrutura-academica-" + date(report.issuedAt()) + ".pdf", pdf.render(report));
    }

    @GetMapping("/professors")
    @Operation(summary = "Exibe os docentes cadastrados, cada um no Centro Acadêmico a que está vinculado")
    public ProfessorsReport professors(@AuthenticationPrincipal Jwt token) {
        return service.professorsReport(accountId(token));
    }

    @GetMapping(value = "/professors.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Exporta em PDF o relatório do cadastro docente")
    public ResponseEntity<byte[]> professorsPdf(@AuthenticationPrincipal Jwt token) {
        ProfessorsReport report = service.professorsReport(accountId(token));
        return pdf("relatorio-cadastro-docente-" + date(report.issuedAt()) + ".pdf", pdf.render(report));
    }

    private static ResponseEntity<byte[]> pdf(String filename, byte[] content) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .body(content);
    }

    private static LocalDate date(Instant issuedAt) {
        return LocalDate.ofInstant(issuedAt, ClockConfig.ZONE);
    }

    private static UUID accountId(Jwt token) {
        return UUID.fromString(token.getSubject());
    }
}
