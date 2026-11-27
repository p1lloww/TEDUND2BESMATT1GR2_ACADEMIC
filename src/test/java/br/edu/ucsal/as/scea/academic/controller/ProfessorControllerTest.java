package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.ProfessorService;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProfessorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorResponse;
import br.edu.ucsal.as.scea.academic.service.dto.ProfessorStatusResponse;
import br.edu.ucsal.as.scea.academic.service.dto.UpdateProfessorRequest;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP layer of the reads of the professor (EST-04, EST-05): routes, status codes, validation, error format, the
 * administrator coming from the token and the Administrador profile (IDA-03, RNF017). The service
 * is a mock; the rules are tested in {@code ProfessorServiceTest}.
 */
@WebMvcTest(ProfessorController.class)
@Import(WebSecurityTestConfig.class)
class ProfessorControllerTest {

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

    // ---------------------------------------------------------------- the changes are sagas (EST-05)

    /** Registering, editing and deactivating also touch the account: the orchestrator does it (ORQ-02 to ORQ-04). */
    @Test
    void changesAreNotPublicRoutesOfTheAcademicServiceAnymore() throws Exception {
        mvc.perform(post("/professors").with(admin()).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(put("/professors/{id}", ID).with(admin()).contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(patch("/professors/{id}/deactivate", ID).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"Afastamento\"}"))
                .andExpect(status().is4xxClientError());
        verifyNoInteractions(service);
    }

    // ---------------------------------------------------------------- queries and access

    @Test
    void searchFiltersAndPaginates() throws Exception {
        when(service.search("ana", "M-", CENTER_ID, RegistrationStatus.ACTIVE, 1, 10)).thenReturn(new PageResponse<>(List.of(response(RegistrationStatus.ACTIVE)), 1, 10, 11, 2));

        mvc.perform(get("/professors").with(admin())
                        .param("name", "ana").param("registrationNumber", "M-").param("centerId", CENTER_ID.toString())
                        .param("status", "ACTIVE").param("page", "1").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value("ana@ucsal.br"))
                // EST-11: the account id, for the profile and password-link routes.
                .andExpect(jsonPath("$.content[0].accountId").value(ACCOUNT_ID.toString()))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void searchWithoutParametersAsksForTheFirstPageOfTwenty() throws Exception {
        when(service.search(null, null, null, null, 0, 20)).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mvc.perform(get("/professors").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void searchRefusesAnInvalidPageOrSize() throws Exception {
        for (String[] invalid : new String[][] {{"page", "-1"}, {"size", "0"}, {"size", "101"}, {"size", "abc"}}) {
            mvc.perform(get("/professors").with(admin()).param(invalid[0], invalid[1]))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void personalDataIsOnlyForTheAdministrator() throws Exception {
        // RNF017 (LGPD) and IDA-03: e-mail and phone never reach the other profiles.
        mvc.perform(get("/professors").with(account("USER", "COLLABORATOR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Acesso negado"));
        mvc.perform(get("/professors/{id}", ID).with(account("USER")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void withoutTokenReturns401() throws Exception {
        mvc.perform(get("/professors"))
                .andExpect(status().isUnauthorized());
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
