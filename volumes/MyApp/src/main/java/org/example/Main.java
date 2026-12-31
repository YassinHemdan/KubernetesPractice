package org.example;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Main {

    private static final Pattern REQUEST_PATTERN =
            Pattern.compile("^request(\\d+)$");

    private static final Path DATA_FILE = loadDataFile();

    public static void main(String[] args) throws IOException {

        HttpServer server = HttpServer.create(
                new InetSocketAddress("0.0.0.0", 8080),
                0
        );

        // Allow multiple HTTP requests to be processed concurrently.
        server.setExecutor(Executors.newFixedThreadPool(10));

        server.createContext("/app1", Main::handleRequest);

        server.start();

        System.out.println("Server running on port 8080");
        System.out.println("Counter file: " + DATA_FILE);
    }

    // ---------------------------------------------------------
    // HTTP HANDLER
    // ---------------------------------------------------------

    private static void handleRequest(HttpExchange exchange)
            throws IOException {

        if (!exchange.getRequestMethod().equalsIgnoreCase("GET")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        try {
            String response = nextRequest();

            sendResponse(exchange, 200, response);

        } catch (IOException e) {

            e.printStackTrace();

            sendResponse(
                    exchange,
                    500,
                    "Internal Server Error"
            );
        }
    }

    // ---------------------------------------------------------
    // COUNTER LOGIC
    // ---------------------------------------------------------

    private static synchronized String nextRequest() throws IOException {

        // Ensure the directory exists.
        Path parent = DATA_FILE.getParent();

        if (parent != null) {
            Files.createDirectories(parent);
        }

        // Read the current file content.
        String currentValue = Files.exists(DATA_FILE)
                ? Files.readString(DATA_FILE, StandardCharsets.UTF_8).trim()
                : "";

        long currentNumber = 0;

        // If the file is not empty, extract the current number.
        if (!currentValue.isEmpty()) {

            Matcher matcher = REQUEST_PATTERN.matcher(currentValue);

            if (!matcher.matches()) {
                throw new IOException(
                        "Unexpected content in counter file: " + currentValue
                );
            }

            try {
                currentNumber = Long.parseLong(matcher.group(1));

            } catch (NumberFormatException e) {
                throw new IOException("Invalid counter value", e);
            }
        }

        // Increment the counter.
        long nextNumber;

        try {
            nextNumber = Math.addExact(currentNumber, 1);

        } catch (ArithmeticException e) {
            throw new IOException("Counter limit reached", e);
        }

        String nextValue = "request" + nextNumber;

        // Overwrite the file with the new value.
        Files.writeString(
                DATA_FILE,
                nextValue,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE
        );

        return nextValue;
    }

    // ---------------------------------------------------------
    // CONFIGURATION
    // ---------------------------------------------------------

    private static Path loadDataFile() {

        Properties properties = new Properties();

        // Load the default application.properties from the JAR.
        try (InputStream input = Main.class
                .getClassLoader()
                .getResourceAsStream("application.properties")) {

            if (input != null) {
                properties.load(
                        new InputStreamReader(input, StandardCharsets.UTF_8)
                );
            }

        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }

        // Load external configuration if provided.
        // External properties override the default properties.
        String externalConfig = System.getenv("APP_CONFIG_FILE");

        if (externalConfig != null && !externalConfig.isBlank()) {

            Path configPath = Path.of(externalConfig);

            try (var reader = Files.newBufferedReader(
                    configPath,
                    StandardCharsets.UTF_8
            )) {

                properties.load(reader);

            } catch (IOException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        // Read the configured data file path.
        String filePath = properties.getProperty(
                "app.data-file",
                "/data/request-counter.txt"
        ).trim();

        if (filePath.isEmpty()) {
            throw new IllegalStateException(
                    "app.data-file must not be empty"
            );
        }

        return Path.of(filePath).toAbsolutePath().normalize();
    }

    // ---------------------------------------------------------
    // HTTP RESPONSE
    // ---------------------------------------------------------

    private static void sendResponse(
            HttpExchange exchange,
            int statusCode,
            String responseText
    ) throws IOException {

        byte[] response = responseText.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type",
                "text/plain; charset=UTF-8"
        );

        exchange.sendResponseHeaders(statusCode, response.length);

        try (OutputStream out = exchange.getResponseBody()) {
            out.write(response);
        }
    }
}