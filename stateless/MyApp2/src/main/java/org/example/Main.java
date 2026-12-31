package org.example;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public class Main {
    public static void main(String[] args) throws IOException {

        // Override this environment variable when deploying elsewhere.
        String firstServiceUrl = System.getenv()
                .getOrDefault("FIRST_SERVICE_URL", "http://localhost:8080/app1");

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();

        HttpServer server = HttpServer.create(
                new InetSocketAddress("0.0.0.0", 8081), 0
        );

        server.createContext("/app2", exchange -> {
            if (!"/app2".equals(exchange.getRequestURI().getPath())) {
                respond(exchange, 404, "Not found\n");
                return;
            }

            if (!"GET".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "GET");
                respond(exchange, 405, "Only GET is allowed\n");
                return;
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(firstServiceUrl))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            int status;
            String body;

            try {
                HttpResponse<String> response = client.send(
                        request,
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
                );

                status = response.statusCode();
                body = response.body();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                status = 503;
                body = "Request interrupted\n";
            } catch (IOException e) {
                status = 502;
                body = "Could not reach the first service\n";
            }

            respond(exchange, status, body);
        });

        server.start();
        System.out.println("Caller server running on port 8081");
    }

    private static void respond(
            HttpExchange exchange, int status, String body
    ) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type", "text/plain; charset=UTF-8"
        );
        exchange.sendResponseHeaders(status, bytes.length);

        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}