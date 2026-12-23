package com.example.spellformula;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AppTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Path DIR = tempDir();

    @LocalServerPort
    int port;

    @DynamicPropertySource
    static void files(DynamicPropertyRegistry registry) {
        registry.add("spellformula.settings-file", () -> DIR.resolve("physics.properties").toString());
        registry.add("spellformula.formula-dir", () -> DIR.resolve("formulas").toString());
    }

    private static Path tempDir() {
        try {
            return Files.createTempDirectory("spellformula-test");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body));
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send("GET", path, null);
    }

    @Test
    void servesThePageItsScriptsAndTheSchema() throws Exception {
        HttpResponse<String> page = get("/");
        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("<script type=\"module\" src=\"js/main.js\">"), page.body());
        assertEquals(200, get("/js/main.js").statusCode());
        assertEquals(200, get("/css/base.css").statusCode());

        HttpResponse<String> viewer = get("/viewer.html");
        assertEquals(200, viewer.statusCode());
        assertTrue(viewer.body().contains("<script type=\"module\" src=\"js/viewer/main.js\">"), viewer.body());
        assertEquals(200, get("/js/viewer/main.js").statusCode());
        assertEquals(200, get("/css/viewer.css").statusCode());

        HttpResponse<String> schema = get("/schema/formula.schema.json");
        assertEquals(200, schema.statusCode());
        assertEquals("Formula", JSON.readTree(schema.body()).path("title").asString());
    }

    @Test
    void listsTheGlyphs() throws Exception {
        JsonNode glyphs = JSON.readTree(get("/api/glyphs").body());
        assertEquals(12, glyphs.size());
        assertEquals("UPSILON", glyphs.get(9).path("id").asString());
    }

    @Test
    void simulatesEveryExampleTheUiOffers() throws Exception {
        JsonNode index = JSON.readTree(get("/examples/index.json").body());
        assertFalse(index.isEmpty());
        for (JsonNode example : index) {
            HttpResponse<String> formula = get("/examples/" + example.path("file").asString());
            assertEquals(200, formula.statusCode(), example.toString());
            HttpResponse<String> sim = send("POST", "/api/simulate", formula.body());
            assertEquals(200, sim.statusCode(), example + ": " + sim.body());
            JsonNode report = JSON.readTree(sim.body());
            JsonNode sent = JSON.readTree(formula.body());
            assertEquals(sent.path("lines").size(), report.path("lines").size());
            // The grades come with the report exactly when the formula has an intent: one per circuit.
            JsonNode evaluation = report.path("evaluation");
            assertEquals(sent.has("intent"), !evaluation.isNull(), example.toString());
            if (sent.has("intent")) {
                long batteries = 0;
                for (JsonNode n : sent.path("nodes")) {
                    if (n.path("kind").asString().equals("battery")) batteries++;
                }
                assertEquals(batteries, evaluation.path("circuits").size(), example.toString());
                assertFalse(evaluation.path("circuits").get(0).path("measures").isEmpty(), example.toString());
            }
        }
    }

    @Test
    void explainsWhyAFormulaIsRefused() throws Exception {
        HttpResponse<String> notJson = send("POST", "/api/simulate", "{nodes");
        assertEquals(400, notJson.statusCode());

        String noZ = """
                {"schemaVersion": 1, "nodes": [{"id": "b", "kind": "battery", "position": {"x": 0, "y": 0}}], "lines": []}
                """;
        HttpResponse<String> bad = send("POST", "/api/simulate", noZ);
        assertEquals(400, bad.statusCode());
        JsonNode body = JSON.readTree(bad.body());
        assertEquals("/nodes/0/position: required property 'z' not found", body.path("problems").get(0).asString());
    }

    @Test
    void savesListsAndDeletesFormulas() throws Exception {
        String formula = get("/examples/y-split.json").body();
        assertEquals(200, send("PUT", "/api/formulas/my%20Y", formula).statusCode());

        JsonNode list = JSON.readTree(get("/api/formulas").body());
        assertEquals(1, list.size());
        assertEquals("my Y", list.get(0).path("name").asString());
        assertEquals("my Y", list.get(0).path("formula").path("name").asString());
        assertTrue(list.get(0).path("error").isNull());
        assertTrue(list.get(0).path("report").isMissingNode());   // listing never simulates
        assertTrue(Files.readString(DIR.resolve("formulas/my Y.json")).contains("\"kind\" : \"battery\""));

        assertEquals(400, send("PUT", "/api/formulas/..%2Fx", formula).statusCode());
        String raised = formula.replaceFirst("\"z\"\\s*:\\s*0", "\"z\": 2");
        assertTrue(raised.contains("\"z\": 2"));
        HttpResponse<String> saved = send("PUT", "/api/formulas/raised", raised);
        assertEquals(200, saved.statusCode(), saved.body());   // a point off the flat sheet is allowed

        assertEquals(200, send("DELETE", "/api/formulas/raised", null).statusCode());
        assertEquals(200, send("DELETE", "/api/formulas/my%20Y", null).statusCode());
        assertEquals(0, JSON.readTree(get("/api/formulas").body()).size());
    }

    @Test
    void savesSettings() throws Exception {
        HttpResponse<String> put = send("PUT", "/api/settings", "{\"wave.speed\": 600}");
        assertEquals(200, put.statusCode(), put.body());
        assertTrue(Files.readString(DIR.resolve("physics.properties")).contains("wave.speed=600"));
        send("PUT", "/api/settings", "{\"wave.speed\": 620}");
        assertEquals(400, send("PUT", "/api/settings", "{\"no.such\": 1}").statusCode());
    }
}
