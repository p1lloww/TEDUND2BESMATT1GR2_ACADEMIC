package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.ShiftService;
import br.edu.ucsal.as.scea.academic.service.dto.CreateShiftRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ShiftResponse;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints of the configurable list of shifts (EST-03, RF012). There is no DELETE (D07).
 */
@RestController
@PreAuthorize(AccessProfiles.ADMIN)
@RequestMapping("/shifts")
@Tag(name = "Turno", description = "Lista configurável de turnos dos cursos (RF012)")
public class ShiftController {

    private final ShiftService service;

    public ShiftController(ShiftService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Lista os turnos; o formulário de curso usa status=ACTIVE")
    public List<ShiftResponse> search(@RequestParam(required = false) RegistrationStatus status) {
        return service.search(status);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Acrescenta um turno à lista")
    public ShiftResponse create(@AuthenticationPrincipal Jwt token, @Valid @RequestBody CreateShiftRequest request) {
        return service.create(administrator(token), request);
    }

    @PatchMapping("/{id}/deactivate")
    @Operation(summary = "Inativa um turno: novos cursos não podem ofertá-lo, os atuais continuam com ele")
    public ShiftResponse deactivate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return service.deactivate(administrator(token), id);
    }

    /** The token subject is the account id (IDA-02); the filter already refused requests without token. */
    private static UUID administrator(Jwt token) {
        return UUID.fromString(token.getSubject());
    }
}
