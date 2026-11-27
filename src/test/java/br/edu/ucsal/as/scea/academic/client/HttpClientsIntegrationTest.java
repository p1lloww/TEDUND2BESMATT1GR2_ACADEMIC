package br.edu.ucsal.as.scea.academic.client;

import static org.assertj.core.api.Assertions.assertThat;

import br.edu.ucsal.as.scea.TestcontainersConfiguration;
import br.edu.ucsal.as.scea.academic.client.FakeServices.Answer;
import br.edu.ucsal.as.scea.academic.client.FakeServices.Call;
import br.edu.ucsal.as.scea.academic.service.AcademicCenterService;
import br.edu.ucsal.as.scea.academic.service.InstitutionService;
import br.edu.ucsal.as.scea.academic.service.ProfessorService;
import br.edu.ucsal.as.scea.academic.service.dto.CreateAcademicCenterRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateInstitutionRequest;
import br.edu.ucsal.as.scea.academic.service.dto.CreateProfessorRequest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The reads of the academic-service in the other services (EST-04), through its public routes as the front-end
 * calls them: a real academic-service (PostgreSQL, RabbitMQ) and fake identity and spaces services found by the load
 * balancer, which record what they receive (route, body, token) and answer what each test sets.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class HttpClientsIntegrationTest {

    private static final String SECRET = "test-secret-with-at-least-32-bytes-for-hs256";
    private static final UUID ADMIN = UUID.randomUUID();

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;
    @Autowired
    private InstitutionService institutions;
    @Autowired
    private AcademicCenterService centers;
    @Autowired
    private ProfessorService professors;

    private UUID center;
    private UUID professor;
    private String token;

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        FakeServices.register(registry, "identity-service", "spaces-service");
    }

    @BeforeEach
    void data() {
        FakeServices.reset();
        String tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        UUID institution = institutions.create(ADMIN, new CreateInstitutionRequest("HC" + tag, "IES HTTP " + tag,
                "hc" + tag.toLowerCase() + "@ucsal.br", "7132038000", null)).id();
        center = centers.create(ADMIN, new CreateAcademicCenterRequest(institution, "CA HTTP " + tag,
                "ca" + tag.toLowerCase() + "@ucsal.br", "7132038100")).id();
        professor = professors.register(ADMIN, new CreateProfessorRequest(center, "M" + tag, "Docente HTTP " + tag,
                "doc" + tag.toLowerCase() + "@ucsal.br", "71999990000")).id();
        token = token();
    }

    /** The account of each professor of the page, in one call, with the token of the administrator (D54). */
    @Test
    void professorListShowsTheAccountGivenByTheIdentityService() throws Exception {
        UUID account = UUID.randomUUID();
        FakeServices.ANSWERS.put("POST /internal/accounts/by-professors",
                Answer.json(200, "{\"accountIds\":{\"" + professor + "\":\"" + account + "\"}}"));

        HttpResponse<String> response = get("/professors/" + professor);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"accountId\":\"" + account + "\"");
        Call call = FakeServices.CALLS.getFirst();
        assertThat(call.service()).isEqualTo("identity-service");
        assertThat(call.body()).contains(professor.toString());
        assertThat(call.authorization()).isEqualTo("Bearer " + token);
    }

    /** D41: the report shows who issued it, by the login e-mail read from the identity-service. */
    @Test
    void reportShowsTheIssuerByTheLoginEmail() throws Exception {
        FakeServices.ANSWERS.put("GET /internal/accounts/" + ADMIN + "/login-email", Answer.json(200, "{\"email\":\"admin@scea.local\"}"));
        FakeServices.ANSWERS.put("GET /internal/accounts/" + ADMIN + "/professor", Answer.json(200, "{\"professorId\":null}"));

        HttpResponse<String> response = get("/academic-reports/structure");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"email\":\"admin@scea.local\"", "\"name\":null");
    }

    /** D28: the spaces-service says the CA has active spaces, so the deactivation is refused, as in the monolith. */
    @Test
    void centerWithActiveSpacesIsNotDeactivated() throws Exception {
        FakeServices.ANSWERS.put("GET /internal/spaces/centers/" + center + "/active", Answer.json(200, "{\"hasActiveSpaces\":true}"));
        // The active professor would block it before the spaces are asked (rule of the monolith).
        professors.deactivate(ADMIN, professor, "Desligamento");

        HttpResponse<String> response = patch("/academic-centers/" + center + "/deactivate");

        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(response.body()).contains("O CA tem espaços acadêmicos ativos.");
    }

    @Test
    void centerWithoutActiveSpacesIsDeactivated() throws Exception {
        FakeServices.ANSWERS.put("GET /internal/spaces/centers/" + center + "/active", Answer.json(200, "{\"hasActiveSpaces\":false}"));
        // The active professor would block it before the spaces are asked (rule of the monolith).
        professors.deactivate(ADMIN, professor, "Desligamento");

        HttpResponse<String> response = patch("/academic-centers/" + center + "/deactivate");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"INACTIVE\"");
    }

    /** A service that answers with an error is a 503 with its name: never a guess (D28) nor a 500. */
    @Test
    void serviceThatFailsAnswers503WithItsName() throws Exception {
        professors.deactivate(ADMIN, professor, "Desligamento");
        FakeServices.ANSWERS.put("GET /internal/spaces/centers/" + center + "/active", Answer.json(500, "{}"));
        FakeServices.ANSWERS.put("POST /internal/accounts/by-professors", Answer.json(500, "{}"));

        HttpResponse<String> deactivation = patch("/academic-centers/" + center + "/deactivate");
        HttpResponse<String> list = get("/professors");

        assertThat(deactivation.statusCode()).isEqualTo(503);
        assertThat(deactivation.body()).contains("O serviço de espaços está indisponível");
        assertThat(list.statusCode()).isEqualTo(503);
        assertThat(list.body()).contains("O serviço de contas de acesso está indisponível");
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(HttpRequest.newBuilder(uri(path)).GET());
    }

    private HttpResponse<String> patch(String path) throws Exception {
        return send(HttpRequest.newBuilder(uri(path)).method("PATCH", HttpRequest.BodyPublishers.noBody()));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.header("Authorization", "Bearer " + token).build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static String token() {
        NimbusJwtEncoder encoder = NimbusJwtEncoder
                .withSecretKey(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")).build();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("scea").subject(ADMIN.toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300)).claim("roles", List.of("ADMIN")).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
