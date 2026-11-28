package br.edu.ucsal.as.scea.academic.controller;

import br.edu.ucsal.as.scea.academic.api.AcademicApi;
import br.edu.ucsal.as.scea.academic.api.ProfessorSummary;
import br.edu.ucsal.as.scea.shared.exception.ServiceUnavailableException;
import br.edu.ucsal.as.scea.shared.security.WebSecurityTestConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP layer of the {@link AcademicApi} for the other services (EST-03): one route per method, the JSON of
 * the records of {@code api/}, a null field for an empty result, validation and the token (D54). The
 * {@link AcademicApi} is a mock; the rules are tested in {@code AcademicApiImplTest}.
 */
@WebMvcTest(InternalAcademicController.class)
@Import(WebSecurityTestConfig.class)
class InternalAcademicControllerTest {

    private static final UUID CENTER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID INSTITUTION_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PROFESSOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

    private static final ProfessorSummary ANA =
            new ProfessorSummary(PROFESSOR_ID, "Ana Souza", CENTER_ID, "Centro de Exatas", INSTITUTION_ID);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AcademicApi academic;

    // ---------------------------------------------------------------- centers

    @Test
    void centerInstitutionReturnsTheInstitution() throws Exception {
        when(academic.findCenterInstitutionId(CENTER_ID)).thenReturn(Optional.of(INSTITUTION_ID));

        mvc.perform(get("/internal/centers/{id}/institution", CENTER_ID).with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.institutionId").value(INSTITUTION_ID.toString()));
    }

    @Test
    void centerInstitutionOfAnUnknownCenterIsNull() throws Exception {
        when(academic.findCenterInstitutionId(CENTER_ID)).thenReturn(Optional.empty());

        mvc.perform(get("/internal/centers/{id}/institution", CENTER_ID).with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.institutionId").value(nullValue()));
    }

    @Test
    void centerActiveAnswersTrueOrFalse() throws Exception {
        UUID inactive = UUID.randomUUID();
        when(academic.isCenterActive(CENTER_ID)).thenReturn(true);
        when(academic.isCenterActive(inactive)).thenReturn(false);

        mvc.perform(get("/internal/centers/{id}/active", CENTER_ID).with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        mvc.perform(get("/internal/centers/{id}/active", inactive).with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    // ---------------------------------------------------------------- accounts

    @Test
    void accountCenterReturnsTheCenterOfTheActiveProfessor() throws Exception {
        when(academic.findActiveAccountCenterId(ACCOUNT_ID)).thenReturn(Optional.of(CENTER_ID));

        mvc.perform(get("/internal/accounts/{id}/center", ACCOUNT_ID).with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.centerId").value(CENTER_ID.toString()));
    }

    @Test
    void accountCenterWithoutActiveProfessorIsNull() throws Exception {
        when(academic.findActiveAccountCenterId(ACCOUNT_ID)).thenReturn(Optional.empty());

        mvc.perform(get("/internal/accounts/{id}/center", ACCOUNT_ID).with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.centerId").value(nullValue()));
    }

    @Test
    void accountProfessorReturnsTheSummaryWithTheFieldsOfTheRecord() throws Exception {
        when(academic.findActiveAccountProfessor(ACCOUNT_ID)).thenReturn(Optional.of(ANA));

        mvc.perform(get("/internal/accounts/{id}/professor", ACCOUNT_ID).with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.professor.professorId").value(PROFESSOR_ID.toString()))
                .andExpect(jsonPath("$.professor.fullName").value("Ana Souza"))
                .andExpect(jsonPath("$.professor.centerId").value(CENTER_ID.toString()))
                .andExpect(jsonPath("$.professor.centerName").value("Centro de Exatas"))
                .andExpect(jsonPath("$.professor.institutionId").value(INSTITUTION_ID.toString()));
    }

    @Test
    void accountProfessorWithoutActiveProfessorIsNull() throws Exception {
        when(academic.findActiveAccountProfessor(ACCOUNT_ID)).thenReturn(Optional.empty());

        mvc.perform(get("/internal/accounts/{id}/professor", ACCOUNT_ID).with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.professor").value(nullValue()));
    }

    @Test
    void identityOffTheAirReturns503() throws Exception {
        when(academic.findActiveAccountProfessor(ACCOUNT_ID))
                .thenThrow(new ServiceUnavailableException("O serviço de identidade está fora do ar."));

        mvc.perform(get("/internal/accounts/{id}/professor", ACCOUNT_ID).with(user()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    // ---------------------------------------------------------------- professors

    @Test
    void professorsReturnsTheSummariesByProfessorId() throws Exception {
        UUID unknown = UUID.randomUUID();
        when(academic.findProfessors(Set.of(PROFESSOR_ID, unknown))).thenReturn(Map.of(PROFESSOR_ID, ANA));

        mvc.perform(post("/internal/professors/summaries").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"professorIds": ["%s", "%s"]}""".formatted(PROFESSOR_ID, unknown)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.professors", aMapWithSize(1)))
                .andExpect(jsonPath("$.professors['%s'].fullName".formatted(PROFESSOR_ID)).value("Ana Souza"))
                .andExpect(jsonPath("$.professors['%s'].institutionId".formatted(PROFESSOR_ID))
                        .value(INSTITUTION_ID.toString()));
    }

    @Test
    void professorsValidatesTheBody() throws Exception {
        mvc.perform(post("/internal/professors/summaries").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[*].field").value(hasItem("professorIds")));

        String tooMany = IntStream.range(0, 201).mapToObj(i -> "\"" + UUID.randomUUID() + "\"")
                .collect(Collectors.joining(",", "{\"professorIds\": [", "]}"));
        mvc.perform(post("/internal/professors/summaries").with(user()).contentType(MediaType.APPLICATION_JSON)
                        .content(tooMany))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[*].field").value(hasItem("professorIds")));
        verifyNoInteractions(academic);
    }

    // ---------------------------------------------------------------- token

    @Test
    void everyRouteNeedsAToken() throws Exception {
        mvc.perform(get("/internal/centers/{id}/institution", CENTER_ID)).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/centers/{id}/active", CENTER_ID)).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/accounts/{id}/center", ACCOUNT_ID)).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/accounts/{id}/professor", ACCOUNT_ID)).andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/professors/summaries").contentType(MediaType.APPLICATION_JSON)
                .content("{\"professorIds\": []}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(academic);
    }

    // ---------------------------------------------------------------- helpers

    /** Any profile will do (D54): the token of the user the spaces-service or the requests-service works for. */
    private static RequestPostProcessor user() {
        return jwt().jwt(token -> token.subject(ACCOUNT_ID.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }
}
