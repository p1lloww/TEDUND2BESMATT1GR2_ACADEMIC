package br.edu.ucsal.as.scea.academic.controller;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import br.edu.ucsal.as.scea.shared.web.PageResponse;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.ProfessorService;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorResponse;
import br.edu.ucsal.as.scea.shared.security.AccessProfiles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints of the professor (EST-04, RF015 to RF018).
 *
 * <p>Only the reads (EST-05): registering, editing and deactivating a professor also touch the access
 * account, so they are sagas of the orchestrator (ORQ-02 to ORQ-04), which the gateway routes there and
 * which call {@code InternalProfessorController}. Rules and validations are in {@link ProfessorService}
 * and in the entity (RNF022, D24). Administrator only (IDA-03, RNF010),
 * which also keeps e-mail and phone away from the other profiles (LGPD, RNF017).
 */
@RestController
@PreAuthorize(AccessProfiles.ADMIN)
@RequestMapping("/professors")
@Tag(name = "Docente", description = "Consulta de docentes e do histórico de situação (RF018, RF020)")
public class ProfessorController {

    private final ProfessorService service;

    public ProfessorController(ProfessorService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Lista os docentes, paginada e ordenada por nome, com filtros opcionais por nome e "
            + "matrícula (contém, sem diferenciar maiúsculas), CA e situação (RF020)")
    public PageResponse<ProfessorResponse> search(@RequestParam(required = false) @Size(max = 150) String name,
                                                  @RequestParam(required = false) @Size(max = 30) String registrationNumber,
                                                  @RequestParam(required = false) UUID centerId,
                                                  @RequestParam(required = false) RegistrationStatus status,
                                                  @RequestParam(defaultValue = PageResponse.FIRST_PAGE) @Min(0) int page,
                                                  @RequestParam(defaultValue = PageResponse.DEFAULT_SIZE)
                                                  @Min(1) @Max(PageResponse.MAX_SIZE) int size) {
        return service.search(name, registrationNumber, centerId, status, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Detalha um docente com o CA e o histórico de situação (data, motivo e administrador)")
    public ProfessorResponse get(@PathVariable UUID id) {
        return service.get(id);
    }
}
