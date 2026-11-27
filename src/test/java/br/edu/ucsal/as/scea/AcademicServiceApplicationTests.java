package br.edu.ucsal.as.scea;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * The skeleton of the academic-service (EST-01): own database migrated by Flyway and the resource
 * server checking the token of the identity-service. Runs against a throwaway PostgreSQL (Testcontainers).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "eureka.client.enabled=false",
        "scea.jwt.secret=" + AcademicServiceApplicationTests.SECRET})
class AcademicServiceApplicationTests {

    static final String SECRET = "test-secret-with-at-least-32-bytes-for-hs256";

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywayCreatesOnlyTheTablesOfTheAcademicModule() {
        List<String> tables = jdbc.queryForList("""
                select table_name from information_schema.tables
                where table_schema = 'scea' and table_name <> 'flyway_schema_history' order by table_name""", String.class);

        // The 12 tables of the module and the outbox of the audit events (EST-06).
        assertThat(tables).hasSize(13).contains("audit_outbox")
                .filteredOn(table -> !table.equals("audit_outbox")).allMatch(table -> table.startsWith("academic_"));
        assertThat(jdbc.queryForObject("select count(*) from scea.academic_shift", Integer.class)).isPositive();
    }

    @Test
    void healthIsOpenForTheStartScripts() throws Exception {
        HttpResponse<String> response = send(get("/actuator/health"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void requestWithoutTokenIsRefused() throws Exception {
        assertThat(send(get("/institutions")).statusCode()).isEqualTo(401);
    }

    @Test
    void tokenSignedWithAnotherSecretIsRefused() throws Exception {
        String forged = token("another-secret-with-at-least-32-bytes-long", Instant.now().plusSeconds(300));

        assertThat(send(get("/institutions").header("Authorization", "Bearer " + forged)).statusCode()).isEqualTo(401);
    }

    @Test
    void expiredTokenIsRefused() throws Exception {
        String expired = token(SECRET, Instant.now().minusSeconds(60));

        assertThat(send(get("/institutions").header("Authorization", "Bearer " + expired)).statusCode()).isEqualTo(401);
    }

    /** A valid token of an administrator reaches the route of the module (EST-02). */
    @Test
    void tokenOfTheIdentityServiceIsAccepted() throws Exception {
        String valid = token(SECRET, Instant.now().plusSeconds(300));

        HttpResponse<String> response = send(get("/institutions").header("Authorization", "Bearer " + valid));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"content\"");
    }

    /** The profiles come from the token: a professor without the Administrador profile is refused (RF001, RF002). */
    @Test
    void profileOfTheTokenIsChecked() throws Exception {
        String professor = token(SECRET, Instant.now().plusSeconds(300), List.of("USER"));

        assertThat(send(get("/institutions").header("Authorization", "Bearer " + professor)).statusCode()).isEqualTo(403);
    }

    /** CORS belongs to the gateway; a second Access-Control-Allow-Origin would make the browser refuse the answer. */
    @Test
    void serviceAddsNoCorsHeader() throws Exception {
        String valid = token(SECRET, Instant.now().plusSeconds(300));
        HttpResponse<String> response = send(get("/institutions")
                .header("Authorization", "Bearer " + valid)
                .header("Origin", "http://localhost:4200"));

        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    /** A token as the identity-service issues it: HS256, issuer "scea", the account in "sub", profiles in "roles". */
    private static String token(String secret, Instant expiresAt) {
        return token(secret, expiresAt, List.of("ADMIN"));
    }

    private static String token(String secret, Instant expiresAt, List<String> roles) {
        NimbusJwtEncoder encoder = NimbusJwtEncoder
                .withSecretKey(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("scea")
                .subject(UUID.randomUUID().toString())
                .issuedAt(expiresAt.minusSeconds(600))
                .expiresAt(expiresAt)
                .claim("roles", roles)
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private HttpRequest.Builder get(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
