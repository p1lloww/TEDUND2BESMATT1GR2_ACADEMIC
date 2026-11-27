package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.service.ProfessorService;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.DeactivateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.RestoreEmailRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdatedProfessorResponse;
import br.edu.ucsal.as.scea.shared.security.AccessProfiles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The steps of the professor in the sagas of the orchestrator, each with its compensation (EST-05, D46):
 *
 * <pre>
 * ORQ-02  POST   /internal/professors                  ──▶ professor without account   │ undo: DELETE /internal/professors/{id}
 * ORQ-03  PUT    /internal/professors/{id}             ──▶ professor + previousEmail   │ undo: PUT    /internal/professors/{id}/email
 * ORQ-04  PATCH  /internal/professors/{id}/deactivate  ──▶ professor inactive          │ undo: PATCH  /internal/professors/{id}/reactivate
 * </pre>
 *
 * <p>Internal routes: the gateway never exposes {@code /internal/**}. They need a valid token, which the
 * orchestrator forwards from the administrator who started the saga (D54); its subject is the
 * administrator of the audit log, as in the monolith. Only translates HTTP: the rules are in
 * {@link ProfessorService} and in the entity (RNF022, D24).
 */
@RestController
@RequestMapping("/internal/professors")
@PreAuthorize(AccessProfiles.AUTHENTICATED)
@Tag(name = "Interno", description = "Rotas entre serviços, nunca expostas pelo gateway (D47)")
public class InternalProfessorController {

    private final ProfessorService service;

    public InternalProfessorController(ProfessorService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastra o docente sem a conta de acesso, que a saga cria em seguida (ORQ-02)")
    public ProfessorResponse register(@AuthenticationPrincipal Jwt token, @Valid @RequestBody CreateProfessorRequest request) {
        return service.register(administrator(token), request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Compensação do ORQ-02: remove o docente recém-cadastrado cuja conta não foi criada "
            + "(recusado se já tiver histórico ou coordenação)")
    public void removeAfterFailedRegistration(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        service.removeAfterFailedRegistration(administrator(token), id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edita o docente e devolve o e-mail que ele tinha, para a saga trocar o login (ORQ-03)")
    public UpdatedProfessorResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                           @Valid @RequestBody UpdateProfessorRequest request) {
        return service.update(administrator(token), id, request);
    }

    @PutMapping("/{id}/email")
    @Operation(summary = "Compensação do ORQ-03: devolve ao docente o e-mail anterior, que a conta recusou trocar")
    public ProfessorResponse restoreEmail(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                          @Valid @RequestBody RestoreEmailRequest request) {
        return service.restoreEmail(administrator(token), id, request.email());
    }

    @PatchMapping("/{id}/deactivate")
    @Operation(summary = "Inativa o docente com o motivo; a saga bloqueia a conta em seguida (ORQ-04)")
    public ProfessorResponse deactivate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                        @Valid @RequestBody DeactivateProfessorRequest request) {
        return service.deactivate(administrator(token), id, request.reason());
    }

    @PatchMapping("/{id}/reactivate")
    @Operation(summary = "Compensação do ORQ-04: reativa o docente cuja conta não pôde ser bloqueada, "
            + "com uma nova entrada no histórico")
    public ProfessorResponse reactivate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return service.reactivate(administrator(token), id);
    }

    /** The token subject is the account id of the administrator who started the saga (IDA-02, D54). */
    private static UUID administrator(Jwt token) {
        return UUID.fromString(token.getSubject());
    }
}
