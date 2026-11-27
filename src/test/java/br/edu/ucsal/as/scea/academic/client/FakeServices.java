package br.edu.ucsal.as.scea.academic.client;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * Fake services for the client tests: each records what it received and answers what the test set for
 * "METHOD /path" (200 with {} when nothing was set). The addresses go to the fixed discovery list
 * ({@code spring.cloud.discovery.client.simple}), so the load balanced clients resolve them as with the Eureka.
 */
public final class FakeServices {

    public record Call(String service, String method, String path, String body, String authorization) {
    }

    public record Answer(int status, String contentType, String body) {
        public static Answer json(int status, String body) {
            return new Answer(status, "application/json", body);
        }
    }

    public static final List<Call> CALLS = new CopyOnWriteArrayList<>();
    public static final Map<String, Answer> ANSWERS = new ConcurrentHashMap<>();
    private static final Map<String, HttpServer> SERVERS = new ConcurrentHashMap<>();

    private FakeServices() {
    }

    public static void register(DynamicPropertyRegistry registry, String... names) {
        for (String name : names) {
            HttpServer server = SERVERS.computeIfAbsent(name, FakeServices::start);
            registry.add("spring.cloud.discovery.client.simple.instances." + name + "[0].uri",
                    () -> "http://localhost:" + server.getAddress().getPort());
        }
    }

    /** A service in the discovery list whose port nobody listens to: connection refused. */
    public static void registerDown(DynamicPropertyRegistry registry, String name) throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        registry.add("spring.cloud.discovery.client.simple.instances." + name + "[0].uri", () -> "http://localhost:" + port);
    }

    public static void reset() {
        CALLS.clear();
        ANSWERS.clear();
    }

    private static HttpServer start(String name) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String key = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
                CALLS.add(new Call(name, exchange.getRequestMethod(), exchange.getRequestURI().getPath(), body,
                        exchange.getRequestHeaders().getFirst("Authorization")));
                Answer answer = ANSWERS.getOrDefault(key, Answer.json(200, "{}"));
                byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", answer.contentType());
                exchange.sendResponseHeaders(answer.status(), bytes.length == 0 ? -1 : bytes.length);
                if (bytes.length > 0) {
                    exchange.getResponseBody().write(bytes);
                }
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
