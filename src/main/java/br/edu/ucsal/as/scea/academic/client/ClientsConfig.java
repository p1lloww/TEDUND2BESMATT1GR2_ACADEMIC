package br.edu.ucsal.as.scea.academic.client;

import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * The HTTP clients of the identity-service and of the spaces-service (EST-04), the same way as in the orchestrator
 * (ORQ-01): interfaces with {@code @HttpExchange} over a load balanced {@link RestClient}.
 */
@Configuration
class ClientsConfig {

    private static final Logger log = LoggerFactory.getLogger(ClientsConfig.class);

    /** The common builder: the Eureka client builds its own RestClient from it to reach localhost:8761. */
    @Bean
    @Primary
    RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    /**
     * The host of the URL is the NAME of the service in the Eureka. The HttpClient of the JDK, because the old
     * HttpURLConnection does not send PATCH (lesson of the ORQ-01). Any error answer of these internal reads is a
     * 503: they fail only when the other service is wrong, never by a rule of the user.
     */
    @Bean
    @LoadBalanced
    RestClient.Builder serviceRestClientBuilder(@Value("${scea.clients.timeout:PT5S}") Duration timeout) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        requests.setReadTimeout(timeout);
        return RestClient.builder()
                .requestFactory(requests)
                .requestInterceptor(new ServiceCallInterceptor())
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                    log.warn("{} {} answered {}", request.getMethod(), request.getURI(), response.getStatusCode().value());
                    throw ServiceCallInterceptor.unavailable(request.getURI().getHost());
                });
    }

    @Bean
    IdentityClient identityClient(@LoadBalanced RestClient.Builder services) {
        return client(services, "http://identity-service", IdentityClient.class);
    }

    @Bean
    SpacesClient spacesClient(@LoadBalanced RestClient.Builder services) {
        return client(services, "http://spaces-service", SpacesClient.class);
    }

    private static <T> T client(RestClient.Builder builder, String baseUrl, Class<T> type) {
        RestClient restClient = builder.clone().baseUrl(baseUrl).build();
        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient)).build().createClient(type);
    }
}
