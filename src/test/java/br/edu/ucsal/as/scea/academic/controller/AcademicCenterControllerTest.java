package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.persistence.RegistrationStatus;
import br.edu.ucsal.as.scea.academic.service.AcademicCenterService;
import br.edu.ucsal.as.scea.academic.service.dto.AcademicCenterResponse;
import br.edu.ucsal.as.scea.academic.service.dto.AssignCoordinatorRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateAcademicCenterRequest;
import br.edu.ucsal.as.scea.shared.exception.BusinessRuleException;
import br.edu.ucsal.as.scea.shared.exception.ResourceNotFoundException;
import br.edu.ucsal.as.scea.shared.security.WebSecurityTestConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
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
 * HTTP layer of the Academic Center (EST-02): routes, status codes, validation and error format.
 * The service is a mock; its rules are tested in {@code AcademicCenterServiceTest}.
 */
@WebMvcTest(AcademicCenterController.class)
@Import(WebSecurityTestConfig.class)
@WithMockUser(roles = "ADMIN")
class AcademicCenterControllerTest {

    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-000000000009");
    private static final UUID INSTITUTION_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AcademicCenterService service;

    @Test
    void createReturns201WithTheCenter() throws Exception {
        when(service.create(eq(ADMIN_ID), any(CreateAcademicCenterRequest.class))).thenReturn(response());

        mvc.perform(post("/academic-centers").with(admin()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"institutionId": "%s", "name": "CCET",
                         "centralEmail": "ccet@ucsal.br", "centralPhone": "7132038100"}""".formatted(INSTITUTION_ID)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.institutionAcronym").value("UCSal"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void createRequiresTheInstitution() throws Exception {
        mvc.perform(post("/academic-centers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name": "CCET", "centralEmail": "ccet@ucsal.br", "centralPhone": "7132038100"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[*].field").value(hasItem("institutionId")))
                .andExpect(jsonPath("$.fields[?(@.field == 'institutionId')].message").value(hasItem("Campo obrigatório.")));
        verifyNoInteractions(service);
    }

    @Test
    void createRefusesCoordinatorOnRegistration() throws Exception {
        // D19: the coordinator is appointed later, by its own endpoint.
        mvc.perform(post("/academic-centers").contentType(MediaType.APPLICATION_JSON).content("""
                        {"institutionId": "%s", "name": "CCET", "centralEmail": "ccet@ucsal.br",
                         "centralPhone": "7132038100", "coordinatorId": "%s"}""".formatted(INSTITUTION_ID, ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0].field").value("coordinatorId"));
    }

    @Test
    void updateRefusesChangingTheInstitution() throws Exception {
        // D27: the IES of the CA is set on registration and does not change.
        mvc.perform(put("/academic-centers/{id}", ID).contentType(MediaType.APPLICATION_JSON).content("""
                        {"institutionId": "%s", "name": "CCET",
                         "centralEmail": "ccet@ucsal.br", "centralPhone": "7132038100"}""".formatted(INSTITUTION_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0].field").value("institutionId"));
        verifyNoInteractions(service);
    }

    @Test
    void searchFiltersAndPaginates() throws Exception {
        when(service.search("ccet", INSTITUTION_ID, RegistrationStatus.ACTIVE, 1, 10)).thenReturn(new PageResponse<>(List.of(response()), 1, 10, 11, 2));

        mvc.perform(get("/academic-centers")
                        .param("name", "ccet").param("institutionId", INSTITUTION_ID.toString())
                        .param("status", "ACTIVE").param("page", "1").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("CCET"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void searchWithoutParametersAsksForTheFirstPageOfTwenty() throws Exception {
        when(service.search(null, null, null, 0, 20)).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mvc.perform(get("/academic-centers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void searchRefusesAnInvalidPageOrSize() throws Exception {
        for (String[] invalid : new String[][] {{"page", "-1"}, {"size", "0"}, {"size", "101"}, {"size", "abc"}}) {
            mvc.perform(get("/academic-centers").param(invalid[0], invalid[1]))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void getUnknownCenterReturns404() throws Exception {
        when(service.get(ID)).thenThrow(new ResourceNotFoundException("CA não encontrado."));

        mvc.perform(get("/academic-centers/{id}", ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("CA não encontrado."));
    }

    @Test
    void deactivateAlreadyInactiveReturns422() throws Exception {
        when(service.deactivate(ADMIN_ID, ID)).thenThrow(new BusinessRuleException("O CA já está inativo."));

        mvc.perform(patch("/academic-centers/{id}/deactivate", ID).with(admin()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value("O CA já está inativo."));
    }

    @Test
    void assignCoordinatorRequiresProfessor() throws Exception {
        mvc.perform(put("/academic-centers/{id}/coordinator", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0].field").value("professorId"));
        verifyNoInteractions(service);
    }

    @Test
    void assignCoordinatorOfAnotherCenterReturns422WithField() throws Exception {
        UUID professorId = UUID.randomUUID();
        when(service.assignCoordinator(eq(ADMIN_ID), eq(ID), eq(new AssignCoordinatorRequest(professorId))))
                .thenThrow(new BusinessRuleException("professorId", "O coordenador deve ser um docente deste CA."));

        mvc.perform(put("/academic-centers/{id}/coordinator", ID).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"professorId\": \"%s\"}".formatted(professorId)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.fields[0].field").value("professorId"))
                .andExpect(jsonPath("$.message").value("O coordenador deve ser um docente deste CA."));
    }

    private static AcademicCenterResponse response() {
        return new AcademicCenterResponse(ID, INSTITUTION_ID, "UCSal", "CCET", "ccet@ucsal.br", "7132038100",
                LocalDate.of(2026, 10, 9), RegistrationStatus.ACTIVE, null, List.of());
    }

    @Test
    void deactivateIsMadeInTheNameOfTheAccountInTheToken() throws Exception {
        // RF021, EST-12: the author of the audit log comes from the token, never from the request.
        mvc.perform(patch("/academic-centers/{id}/deactivate", ID).with(admin())).andExpect(status().isOk());

        verify(service).deactivate(ADMIN_ID, ID);
    }

    @Test
    void updateIsMadeInTheNameOfTheAccountInTheToken() throws Exception {
        // The account id and the CA id are both UUIDs: a swapped argument would compile.
        mvc.perform(put("/academic-centers/{id}", ID).with(admin()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"name": "CCET", "centralEmail": "ccet@ucsal.br", "centralPhone": "7132038100"}"""))
                .andExpect(status().isOk());

        verify(service).update(eq(ADMIN_ID), eq(ID), any());
    }

    /** A valid token of an administrator, as the JWT converter of IDA-02 builds it. */
    private static RequestPostProcessor admin() {
        return jwt().jwt(token -> token.subject(ADMIN_ID.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
