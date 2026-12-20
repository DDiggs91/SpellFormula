package com.example.spellformula;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.spellformula.web.WorkbenchServer;
import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppTest {

    @Test
    void serverSimulatesSavesAndServesThePage(@TempDir Path dir) throws Exception {
        HttpServer server = new WorkbenchServer(dir.resolve("physics.properties"), dir.resolve("formulas")).start(0);
        try {
            String base = "http://localhost:" + server.getAddress().getPort();
            HttpClient http = HttpClient.newHttpClient();
            HttpResponse<String> pattern = http.send(HttpRequest.newBuilder(URI.create(base + "/api/pattern"))
                    .POST(HttpRequest.BodyPublishers.ofString("{\"pattern\":\"a-----a-\"}")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, pattern.statusCode(), pattern.body());
            String formula = pattern.body();

            HttpResponse<String> sim = http.send(HttpRequest.newBuilder(URI.create(base + "/api/simulate"))
                    .POST(HttpRequest.BodyPublishers.ofString(formula)).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, sim.statusCode());
            assertTrue(sim.body().contains("\"resonanceNote\":\"A4\""), sim.body());

            HttpResponse<String> save = http.send(HttpRequest.newBuilder(URI.create(base + "/api/formulas/single%20A"))
                    .PUT(HttpRequest.BodyPublishers.ofString(formula)).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, save.statusCode());
            HttpResponse<String> list = http.send(HttpRequest.newBuilder(URI.create(base + "/api/formulas")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertTrue(list.body().contains("\"name\":\"single A\""), list.body());

            HttpResponse<String> bad = http.send(HttpRequest.newBuilder(URI.create(base + "/api/formulas/..%2Fx"))
                    .PUT(HttpRequest.BodyPublishers.ofString(formula)).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(400, bad.statusCode());

            HttpResponse<String> page = http.send(HttpRequest.newBuilder(URI.create(base + "/")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, page.statusCode());
        } finally {
            server.stop(0);
        }
    }
}
