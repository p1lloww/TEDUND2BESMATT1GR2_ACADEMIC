package br.edu.ucsal.as.scea.academic.client;

import br.edu.ucsal.as.scea.shared.exception.ServiceUnavailableException;
import java.io.IOException;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Runs around every call of the academic-service to another service (EST-04), as in the orchestrator (ORQ-01):
 * forwards the {@code Authorization} of the request being served (D54) and turns "cannot reach the service" (no
 * instance in the Eureka, connection refused, time out) into a 503 with the name of the service.
 */
class ServiceCallInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(ServiceCallInterceptor.class);

    static final Map<String, String> NAMES = Map.of(
            "identity-service", "de contas de acesso",
            "spaces-service", "de espaços");

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            String authorization = attributes.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
            if (authorization != null) {
                request.getHeaders().set(HttpHeaders.AUTHORIZATION, authorization);
            }
        }
        try {
            return execution.execute(request, body);
        } catch (IOException | IllegalStateException unreachable) {
            // IllegalStateException: "No instances available for <service>" from the load balancer.
            log.warn("{} {} not reached: {}", request.getMethod(), request.getURI(), unreachable.toString());
            throw unavailable(request.getURI().getHost());
        }
    }

    static ServiceUnavailableException unavailable(String service) {
        return new ServiceUnavailableException("O serviço " + NAMES.getOrDefault(service, service)
                + " está indisponível; não foi possível completar a operação. Tente novamente mais tarde.");
    }
}
