package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.service.dto.InstitutionSummaryResponse;
import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.InstitutionService;
import br.edu.ucsal.as.scea.academic.service.dto.CreateInstitutionRequest;
import br.edu.ucsal.as.scea.academic.service.dto.InstitutionDetailsResponse;
import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import br.edu.ucsal.as.scea.shared.security.WebSecurityTestConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import br.edu.ucsal.as.scea.shared.web.PageResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP layer of the IES (EST-01): routes, status codes, validation and error format.
 * The service is a mock; its rules are tested in {@code InstitutionServiceTest}.
 */
@WebMvcTest(InstitutionController.class)
@Import(WebSecurityTestConfig.class)
@WithMockUser(roles = "ADMIN")
class InstitutionControllerTest {

    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-000000000009");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private InstitutionService service;

    @Test
    void createReturns201WithTheInstitution() throws Exception {
        when(service.create(eq(ADMIN_ID), any(CreateInstitutionRequest.class))).thenReturn(details(RegistrationStatus.ACTIVE));

        mvc.perform(post("/institutions").with(admin()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"acronym": "UCSal", "name": "Universidade Católica do Salvador",
                         "centralEmail": "contato@ucsal.br", "centralPhone": "7132038000",
                         "rectorName": "Maria"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.registeredAt").value("2026-10-06"));
    }

    @Test
    void createValidatesRequiredFieldsAndPhone() throws Exception {
        mvc.perform(post("/institutions").contentType(MediaType.APPLICATION_JSON).content("""
                        {"acronym": "", "name": "UCSal", "centralEmail": "invalido", "centralPhone": "(71) 3203"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[*].field").value(hasItem("acronym")))
                .andExpect(jsonPath("$.fields[*].field").value(hasItem("centralEmail")))
                .andExpect(jsonPath("$.fields[?(@.field == 'centralPhone')].message")
                        .value(hasItem("Informe DDD e número, só dígitos (10 ou 11).")));
        verifyNoInteractions(service);
    }

    @Test
    void createRefusesStatusSentByTheClient() throws Exception {
        mvc.perform(post("/institutions").contentType(MediaType.APPLICATION_JSON).content("""
                        {"acronym": "UCSal", "name": "UCSal", "centralEmail": "a@b.com",
                         "centralPhone": "7132038000", "status": "INACTIVE"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0].field").value("status"));
    }

    @Test
    void getUnknownInstitutionReturns404() throws Exception {
        when(service.get(ID)).thenThrow(new ResourceNotFoundException("IES não encontrada."));

        mvc.perform(get("/institutions/{id}", ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("IES não encontrada."));
    }

    @Test
    void invalidIdReturns400() throws Exception {
        mvc.perform(get("/institutions/{id}", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0].field").value("id"));
    }

    @Test
    void searchFiltersAndPaginates() throws Exception {
        when(service.search("católica", "ucs", RegistrationStatus.ACTIVE, 1, 10)).thenReturn(new PageResponse<>(List.of(new InstitutionSummaryResponse(ID, "UCSAL", "Universidade Católica do Salvador", "ucsal@ucsal.br", "7132038000", LocalDate.of(2026, 10, 1), RegistrationStatus.ACTIVE, null)), 1, 10, 11, 2));

        mvc.perform(get("/institutions")
                        .param("name", "católica").param("acronym", "ucs")
                        .param("status", "ACTIVE").param("page", "1").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].acronym").value("UCSAL"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void searchWithoutParametersAsksForTheFirstPageOfTwenty() throws Exception {
        when(service.search(null, null, null, 0, 20)).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mvc.perform(get("/institutions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void searchRefusesAnInvalidPageOrSize() throws Exception {
        for (String[] invalid : new String[][] {{"page", "-1"}, {"size", "0"}, {"size", "101"}, {"size", "abc"}}) {
            mvc.perform(get("/institutions").param(invalid[0], invalid[1]))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void deactivateAlreadyInactiveReturns422() throws Exception {
        when(service.deactivate(ADMIN_ID, ID)).thenThrow(new BusinessRuleException("A IES já está inativa."));

        mvc.perform(patch("/institutions/{id}/deactivate", ID).with(admin()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value("A IES já está inativa."));
    }

    @Test
    void appointRectorRequiresName() throws Exception {
        mvc.perform(put("/institutions/{id}/rector", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0].field").value("name"));
        verifyNoInteractions(service);
    }

    @Test
    void appointRectorReturnsTheInstitution() throws Exception {
        when(service.appointRector(eq(ADMIN_ID), eq(ID), any())).thenReturn(details(RegistrationStatus.ACTIVE));

        mvc.perform(put("/institutions/{id}/rector", ID).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Maria\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acronym").value("UCSal"));
    }

    // ---------------------------------------------------------------- authorization (IDA-03)

    @Test
    @WithAnonymousUser
    void withoutTokenReturns401() throws Exception {
        mvc.perform(get("/institutions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Não autenticado"));
        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = {"USER", "COLLABORATOR"})
    void professorProfilesCannotManageInstitutions() throws Exception {
        // RNF010: hiding the menu in the front is not enough; the back refuses on its own.
        mvc.perform(post("/institutions").contentType(MediaType.APPLICATION_JSON).content("""
                        {"acronym": "UCSal", "name": "UCSal", "centralEmail": "a@b.com", "centralPhone": "7132038000"}"""))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Acesso negado"));
        verifyNoInteractions(service);
    }

    private static InstitutionDetailsResponse details(RegistrationStatus status) {
        return new InstitutionDetailsResponse(ID, "UCSal", "Universidade Católica do Salvador", "contato@ucsal.br",
                "7132038000", LocalDate.of(2026, 10, 6), status, null, List.of(), List.of());
    }

    @Test
    void deactivateIsMadeInTheNameOfTheAccountInTheToken() throws Exception {
        // RF021, EST-12: the author of the audit log comes from the token, never from the request.
        mvc.perform(patch("/institutions/{id}/deactivate", ID).with(admin())).andExpect(status().isOk());

        verify(service).deactivate(ADMIN_ID, ID);
    }

    @Test
    void everyOtherChangeIsMadeInTheNameOfTheAccountInTheToken() throws Exception {
        // The account id and the path ids are all UUIDs: a swapped argument would compile, so each route is checked.
        UUID proRectorateId = UUID.fromString("00000000-0000-0000-0000-000000000005");

        mvc.perform(put("/institutions/{id}", ID).with(admin()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"acronym": "UCSal", "name": "Universidade Católica do Salvador",
                         "centralEmail": "contato@ucsal.br", "centralPhone": "7132038000"}"""))
                .andExpect(status().isOk());
        mvc.perform(post("/institutions/{id}/pro-rectorates", ID).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Graduação\", \"proRectorName\": \"João\"}"))
                .andExpect(status().isCreated());
        mvc.perform(put("/institutions/{id}/pro-rectorates/{proRectorateId}", ID, proRectorateId).with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"Ensino de Graduação\"}"))
                .andExpect(status().isOk());
        mvc.perform(put("/institutions/{id}/pro-rectorates/{proRectorateId}/pro-rector", ID, proRectorateId).with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"Ana\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/institutions/{id}/pro-rectorates/{proRectorateId}/deactivate", ID, proRectorateId).with(admin()))
                .andExpect(status().isOk());

        verify(service).update(eq(ADMIN_ID), eq(ID), any());
        verify(service).addProRectorate(eq(ADMIN_ID), eq(ID), any());
        verify(service).renameProRectorate(eq(ADMIN_ID), eq(ID), eq(proRectorateId), any());
        verify(service).appointProRector(eq(ADMIN_ID), eq(ID), eq(proRectorateId), any());
        verify(service).deactivateProRectorate(ADMIN_ID, ID, proRectorateId);
    }

    /** A valid token of an administrator, as the JWT converter of IDA-02 builds it. */
    private static RequestPostProcessor admin() {
        return jwt().jwt(token -> token.subject(ADMIN_ID.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
