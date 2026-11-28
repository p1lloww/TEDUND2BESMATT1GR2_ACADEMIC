package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.api.AcademicApi;
import br.edu.ucsal.as.scea.academic.service.dto.AccountCenterResponse;
import br.edu.ucsal.as.scea.academic.service.dto.AccountProfessorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.CenterActiveResponse;
import br.edu.ucsal.as.scea.academic.service.dto.CenterInstitutionResponse;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorSummariesRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorSummariesResponse;
import br.edu.ucsal.as.scea.shared.security.AccessProfiles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The {@link AcademicApi} for the spaces-service and the requests-service (EST-03, D47), one route per method:
 *
 * <pre>
 * GET  /internal/centers/{centerId}/institution  ──▶ {institutionId}          findCenterInstitutionId     (RN030, D26)
 * GET  /internal/centers/{centerId}/active       ──▶ {active}                 isCenterActive              (RN008, RN013)
 * GET  /internal/accounts/{accountId}/center     ──▶ {centerId}               findActiveAccountCenterId   (RN015)
 * GET  /internal/accounts/{accountId}/professor  ──▶ {professor}              findActiveAccountProfessor  (RN030, RF039)
 * POST /internal/professors/summaries            ──▶ {professors: {id: ...}}  findProfessors              (RF030, RF042)
 * </pre>
 *
 * <p>An empty result is a 200 with a null field, not a 404, as in the identity-service (IDA-04): a 404 would
 * not tell "nothing found" from "wrong route". The gateway never exposes {@code /internal/**}; the routes need
 * the token of the user the caller works for (D54). Only translates HTTP: the rules are in the
 * {@code AcademicApiImpl} (RNF022).
 */
@RestController
@RequestMapping("/internal")
@PreAuthorize(AccessProfiles.AUTHENTICATED)
@Tag(name = "Interno", description = "Rotas entre serviços, nunca expostas pelo gateway (D47)")
public class InternalAcademicController {

    private final AcademicApi academic;

    public InternalAcademicController(AcademicApi academic) {
        this.academic = academic;
    }

    @GetMapping("/centers/{centerId}/institution")
    @Operation(summary = "IES do centro acadêmico; institutionId nulo se o CA não existe (RN030, D26)")
    public CenterInstitutionResponse centerInstitution(@PathVariable UUID centerId) {
        return new CenterInstitutionResponse(academic.findCenterInstitutionId(centerId).orElse(null));
    }

    @GetMapping("/centers/{centerId}/active")
    @Operation(summary = "Se o centro acadêmico existe e está ativo (RN008, RN013)")
    public CenterActiveResponse centerActive(@PathVariable UUID centerId) {
        return new CenterActiveResponse(academic.isCenterActive(centerId));
    }

    @GetMapping("/accounts/{accountId}/center")
    @Operation(summary = "CA do docente ativo da conta; centerId nulo se a conta não tem docente ativo (RN015)")
    public AccountCenterResponse accountCenter(@PathVariable UUID accountId) {
        return new AccountCenterResponse(academic.findActiveAccountCenterId(accountId).orElse(null));
    }

    @GetMapping("/accounts/{accountId}/professor")
    @Operation(summary = "Docente ativo da conta, com o CA e a IES; professor nulo se a conta não tem docente "
            + "ativo (RN030, RF039)")
    public AccountProfessorResponse accountProfessor(@PathVariable UUID accountId) {
        return new AccountProfessorResponse(academic.findActiveAccountProfessor(accountId).orElse(null));
    }

    /** A query with a body: a page of requests sends up to 200 ids, too many for a URL. */
    @PostMapping("/professors/summaries")
    @Operation(summary = "Vários docentes, ativos ou não, numa consulta só (RF030, RF042); id desconhecido fica de fora")
    public ProfessorSummariesResponse professors(@Valid @RequestBody ProfessorSummariesRequest request) {
        return new ProfessorSummariesResponse(academic.findProfessors(request.professorIds()));
    }
}
