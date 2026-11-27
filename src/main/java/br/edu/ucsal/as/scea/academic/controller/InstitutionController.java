package br.edu.ucsal.as.scea.academic.controller;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import br.edu.ucsal.as.scea.shared.web.PageResponse;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.InstitutionService;
import br.edu.ucsal.as.scea.academic.service.dto.AppointProRectorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.AppointRectorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateInstitutionRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProRectorateRequest;
import br.edu.ucsal.as.scea.academic.service.dto.InstitutionDetailsResponse;
import br.edu.ucsal.as.scea.academic.service.dto.InstitutionSummaryResponse;
import br.edu.ucsal.as.scea.academic.service.dto.RenameProRectorateRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateInstitutionRequest;
import br.edu.ucsal.as.scea.shared.security.AccessProfiles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints of the IES, its rector and its pro-rectorates (EST-01, RF004 to RF008).
 *
 * <p>Only translates HTTP to service calls: rules and validations are in {@link InstitutionService}
 * (RNF022). There is no DELETE (D07). Administrator only (IDA-03, RNF010);
 * the account in the token is the author of the audit log (RF021, EST-12).
 */
@RestController
@PreAuthorize(AccessProfiles.ADMIN)
@RequestMapping("/institutions")
@Tag(name = "IES", description = "Instituição de Ensino Superior, reitor e pró-reitorias (RF004 a RF008)")
public class InstitutionController {

    private final InstitutionService service;

    public InstitutionController(InstitutionService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Lista as IES, paginada e ordenada por sigla, com filtros opcionais por nome, sigla "
            + "(contém, sem diferenciar maiúsculas) e situação (RF020)")
    public PageResponse<InstitutionSummaryResponse> search(@RequestParam(required = false) @Size(max = 150) String name,
                                                           @RequestParam(required = false) @Size(max = 20) String acronym,
                                                           @RequestParam(required = false) RegistrationStatus status,
                                                           @RequestParam(defaultValue = PageResponse.FIRST_PAGE) @Min(0) int page,
                                                           @RequestParam(defaultValue = PageResponse.DEFAULT_SIZE)
                                                           @Min(1) @Max(PageResponse.MAX_SIZE) int size) {
        return service.search(name, acronym, status, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Detalha uma IES com reitor, histórico de reitores e pró-reitorias")
    public InstitutionDetailsResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastra uma IES (ativa, com a data de hoje) e, opcionalmente, o reitor")
    public InstitutionDetailsResponse create(@AuthenticationPrincipal Jwt token,
                                             @Valid @RequestBody CreateInstitutionRequest request) {
        return service.create(administrator(token), request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edita os dados cadastrais da IES")
    public InstitutionDetailsResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                             @Valid @RequestBody UpdateInstitutionRequest request) {
        return service.update(administrator(token), id, request);
    }

    @PatchMapping("/{id}/deactivate")
    @Operation(summary = "Inativa a IES (não há exclusão)")
    public InstitutionDetailsResponse deactivate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return service.deactivate(administrator(token), id);
    }

    @PutMapping("/{id}/rector")
    @Operation(summary = "Nomeia um novo reitor; o anterior vai para o histórico")
    public InstitutionDetailsResponse appointRector(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                                    @Valid @RequestBody AppointRectorRequest request) {
        return service.appointRector(administrator(token), id, request);
    }

    @PostMapping("/{id}/pro-rectorates")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastra uma pró-reitoria com o pró-reitor")
    public InstitutionDetailsResponse addProRectorate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                                         @Valid @RequestBody CreateProRectorateRequest request) {
        return service.addProRectorate(administrator(token), id, request);
    }

    @PutMapping("/{id}/pro-rectorates/{proRectorateId}")
    @Operation(summary = "Renomeia uma pró-reitoria")
    public InstitutionDetailsResponse renameProRectorate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                                         @PathVariable UUID proRectorateId,
                                                         @Valid @RequestBody RenameProRectorateRequest request) {
        return service.renameProRectorate(administrator(token), id, proRectorateId, request);
    }

    @PutMapping("/{id}/pro-rectorates/{proRectorateId}/pro-rector")
    @Operation(summary = "Nomeia um novo pró-reitor; o anterior vai para o histórico")
    public InstitutionDetailsResponse appointProRector(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                                       @PathVariable UUID proRectorateId,
                                                       @Valid @RequestBody AppointProRectorRequest request) {
        return service.appointProRector(administrator(token), id, proRectorateId, request);
    }

    @PatchMapping("/{id}/pro-rectorates/{proRectorateId}/deactivate")
    @Operation(summary = "Inativa uma pró-reitoria")
    public InstitutionDetailsResponse deactivateProRectorate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                                             @PathVariable UUID proRectorateId) {
        return service.deactivateProRectorate(administrator(token), id, proRectorateId);
    }

    /** The token subject is the account id (IDA-02); the filter already refused requests without token. */
    private static UUID administrator(Jwt token) {
        return UUID.fromString(token.getSubject());
    }
}
