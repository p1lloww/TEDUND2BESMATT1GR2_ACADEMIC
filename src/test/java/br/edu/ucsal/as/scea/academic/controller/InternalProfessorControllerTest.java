package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.ProfessorService;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorStatusResponse;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.UpdatedProfessorResponse;
import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import br.edu.ucsal.as.scea.shared.exception.ConflictException;
import br.edu.ucsal.as.scea.shared.security.WebSecurityTestConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import br.edu.ucsal.as.scea.shared.web.PageResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP layer of the steps of the professor in the sagas and their compensations (EST-05): routes, status
 * codes, validation, error format and the administrator coming from the forwarded token (D54). The service
 * is a mock; the rules are tested in {@code ProfessorServiceTest} and {@code ProfessorTest}.
 */
@WebMvcTest(InternalProfessorController.class)
@Import(WebSecurityTestConfig.class)
class InternalProfessorControllerTest {

    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final UUID CENTER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-000000000009");
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

    private static final String CREATE_BODY = """
            {"centerId": "%s", "registrationNumber": "M-1", "fullName": "Ana Souza",
             "email": "ana@ucsal.br", "phone": "71999990000"}""".formatted(CENTER_ID);

    private static final String UPDATE_BODY = """
            {"registrationNumber": "M-1", "fullName": "Ana Souza", "email": "ana.souza@ucsal.br",
             "phone": "71999990000"}""";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ProfessorService service;

    // ---------------------------------------------------------------- create

    @Test
    void registerReturns201WithTheProfessorAndTheAdministratorFromTheToken() throws Exception {
        when(service.register(eq(ADMIN_ID), any(CreateProfessorRequest.class))).thenReturn(response(RegistrationStatus.ACTIVE));

        mvc.perform(post("/internal/professors").with(admin()).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void createValidatesTheBody() throws Exception {
        mvc.perform(post("/internal/professors").with(admin()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"registrationNumber": " ", "fullName": "Ana", "email": "not-an-email", "phone": "123"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[*].field").value(hasItem("centerId")))
                .andExpect(jsonPath("$.fields[*].field").value(hasItem("registrationNumber")))
                .andExpect(jsonPath("$.fields[*].field").value(hasItem("email")))
                .andExpect(jsonPath("$.fields[*].field").value(hasItem("phone")))
                .andExpect(jsonPath("$.fields[*].field").value(not(hasItem("fullName"))));
        verifyNoInteractions(service);
    }

    @Test
    void createWithEmailInUseReturns409() throws Exception {
        when(service.register(eq(ADMIN_ID), any(CreateProfessorRequest.class)))
                .thenThrow(new ConflictException("email", "Já existe um docente com este e-mail."));

        mvc.perform(post("/internal/professors").with(admin()).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.fields[0].field").value("email"))
                .andExpect(jsonPath("$.fields[0].message").value("Já existe um docente com este e-mail."));
    }

    // ---------------------------------------------------------------- update

    @Test
    void updateReturns200WithThePreviousEmail() throws Exception {
        when(service.update(eq(ADMIN_ID), eq(ID), any(UpdateProfessorRequest.class)))
                .thenReturn(new UpdatedProfessorResponse(response(RegistrationStatus.ACTIVE), "ana@ucsal.br"));

        mvc.perform(put("/internal/professors/{id}", ID).with(admin()).contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.professor.id").value(ID.toString()))
                .andExpect(jsonPath("$.previousEmail").value("ana@ucsal.br"));
    }

    @Test
    void updateRefusesTheCenter() throws Exception {
        // D30: the CA is fixed after registration; centerId is an unknown field of the edition.
        mvc.perform(put("/internal/professors/{id}", ID).with(admin()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"centerId": "%s", "registrationNumber": "M-1", "fullName": "Ana Souza",
                         "email": "ana@ucsal.br", "phone": "71999990000"}""".formatted(CENTER_ID)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    // ---------------------------------------------------------------- deactivate

    @Test
    void deactivateSendsTheReasonAndTheAdministrator() throws Exception {
        when(service.deactivate(ADMIN_ID, ID, "Afastamento")).thenReturn(response(RegistrationStatus.INACTIVE));

        mvc.perform(patch("/internal/professors/{id}/deactivate", ID).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"Afastamento\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"))
                .andExpect(jsonPath("$.statusHistory[0].reason").value("Afastamento"))
                .andExpect(jsonPath("$.statusHistory[0].changedByAccountId").value(ADMIN_ID.toString()));
    }

    @Test
    void deactivateWithoutReasonReturns400() throws Exception {
        mvc.perform(patch("/internal/professors/{id}/deactivate", ID).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0].field").value("reason"));
        verifyNoInteractions(service);
    }

    @Test
    void deactivateAnInactiveProfessorReturns422() throws Exception {
        when(service.deactivate(ADMIN_ID, ID, "Outro"))
                .thenThrow(new BusinessRuleException("O docente já está inativo."));

        mvc.perform(patch("/internal/professors/{id}/deactivate", ID).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"Outro\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("O docente já está inativo."));
    }

    // ---------------------------------------------------------------- compensations (D55)

    @Test
    void removeAfterFailedRegistrationReturns204() throws Exception {
        mvc.perform(delete("/internal/professors/{id}", ID).with(admin())).andExpect(status().isNoContent());

        verify(service).removeAfterFailedRegistration(ADMIN_ID, ID);
    }

    @Test
    void removeOfAProfessorWithHistoryReturns422() throws Exception {
        doThrow(new BusinessRuleException("O docente já tem histórico de situação e não pode ser removido."))
                .when(service).removeAfterFailedRegistration(ADMIN_ID, ID);

        mvc.perform(delete("/internal/professors/{id}", ID).with(admin()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("O docente já tem histórico de situação e não pode ser removido."));
    }

    @Test
    void restoreEmailSendsThePreviousOne() throws Exception {
        when(service.restoreEmail(ADMIN_ID, ID, "ana@ucsal.br")).thenReturn(response(RegistrationStatus.ACTIVE));

        mvc.perform(put("/internal/professors/{id}/email", ID).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"ana@ucsal.br\"}"))
                .andExpect(status().isOk());
        verify(service).restoreEmail(ADMIN_ID, ID, "ana@ucsal.br");
    }

    @Test
    void reactivateReturns200() throws Exception {
        when(service.reactivate(ADMIN_ID, ID)).thenReturn(response(RegistrationStatus.ACTIVE));

        mvc.perform(patch("/internal/professors/{id}/reactivate", ID).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    /** D54: the orchestrator forwards the token of the administrator; no profile is checked on internal routes. */
    @Test
    void internalRoutesNeedAToken() throws Exception {
        mvc.perform(patch("/internal/professors/{id}/reactivate", ID)).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    // ---------------------------------------------------------------- helpers

    private static RequestPostProcessor admin() {
        return account("ADMIN");
    }

    /** A valid token of the account, with the given profiles, as the JWT converter of IDA-02 builds it. */
    private static RequestPostProcessor account(String... roles) {
        return jwt().jwt(token -> token.subject(ADMIN_ID.toString()))
                .authorities(Arrays.stream(roles).map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                        .toArray(GrantedAuthority[]::new));
    }

    private static ProfessorResponse response(RegistrationStatus status) {
        List<ProfessorStatusResponse> history = status == RegistrationStatus.ACTIVE
                ? List.of()
                : List.of(new ProfessorStatusResponse(UUID.randomUUID(), status, "Afastamento",
                        Instant.parse("2026-10-10T13:00:00Z"), ADMIN_ID));
        return new ProfessorResponse(ID, ACCOUNT_ID, CENTER_ID, "CCET", "M-1", "Ana Souza", "ana@ucsal.br", "71999990000",
                LocalDate.of(2026, 10, 10), status, history);
    }
}
