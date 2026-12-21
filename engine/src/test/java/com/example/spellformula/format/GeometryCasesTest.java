package com.example.spellformula.format;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.spellformula.engine.Curve;
import com.example.spellformula.format.FormulaDocument.Body;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The geometry cases the UI's copy of the curve and surface rules (ui/src/ts/geometry.ts) is checked
 * against too (ui/scripts/check-geometry.ts), so the two can't drift apart.
 */
class GeometryCasesTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final double CLOSE = 1e-9;

    private static JsonNode cases() {
        try (var in = GeometryCasesTest.class.getResourceAsStream("/geometry-cases.json")) {
            return JSON.readTree(in.readAllBytes());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Stream<Named<JsonNode>> list(String key) {
        List<Named<JsonNode>> out = new ArrayList<>();
        cases().path(key).forEach(c -> out.add(Named.of(c.path("name").asString(), c)));
        return out.stream();
    }

    static Stream<Named<JsonNode>> lines() {
        return list("lines");
    }

    static Stream<Named<JsonNode>> refused() {
        return list("refused");
    }

    static Stream<Named<JsonNode>> points() {
        return list("points");
    }

    private static JsonNode object(String id) {
        for (JsonNode o : cases().path("objects")) {
            if (o.path("id").asString().equals(id)) return o;
        }
        throw new IllegalArgumentException("No object " + id);
    }

    private static double[] xyz(JsonNode v) {
        return new double[] {v.get(0).asDouble(), v.get(1).asDouble(), v.get(2).asDouble()};
    }

    private static String position(JsonNode v) {
        return "{\"x\": %s, \"y\": %s, \"z\": %s}".formatted(v.get(0), v.get(1), v.get(2));
    }

    /** A board with the case's object and one line between its two points, as the loader reads it. */
    private static String board(JsonNode c) {
        String on = c.path("object").asString();
        return """
                {"schemaVersion": 1, "objects": [%s],
                 "nodes": [{"id": "a", "kind": "battery", "position": %s, "on": "%s"},
                           {"id": "b", "kind": "output", "position": %s, "on": "%s"}],
                 "lines": [{"from": "a", "to": "b"}]}""".formatted(object(on), position(c.path("a")), on, position(c.path("b")), on);
    }

    private static List<String> faces(Body b, double[] p) {
        return Surfaces.faces(b, p).stream().sorted().toList();
    }

    private static List<String> strings(JsonNode list) {
        List<String> out = new ArrayList<>();
        list.forEach(x -> out.add(x.asString()));
        return out;
    }

    @ParameterizedTest
    @MethodSource("lines")
    void lineFollowsItsSurface(JsonNode c) {
        FormulaDocument doc = FormulaFormat.read(board(c));
        Body body = doc.objectList().getFirst();
        double[] a = xyz(c.path("a")), b = xyz(c.path("b"));
        assertEquals(strings(c.path("facesA")), faces(body, a));
        assertEquals(strings(c.path("facesB")), faces(body, b));
        Curve curve = Surfaces.curves(doc)[0];
        String kind = curve == null ? "straight" : curve instanceof Curve.Arc ? "arc" : "helix";
        assertEquals(c.path("curve").asString(), kind);
        double[] mid = new double[3];
        if (curve == null) {
            for (int k = 0; k < 3; k++) mid[k] = (a[k] + b[k]) / 2;
            assertEquals(c.path("length").asDouble(), Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2)), CLOSE);
            assertNull(c.get("turn"));
        } else {
            mid = curve.at(a, b, 0.5);
            assertEquals(c.path("length").asDouble(), curve.length(a, b), CLOSE);
            assertEquals(c.path("turn").asDouble(), curve.turn(a, b), CLOSE);
        }
        assertArrayEquals(xyz(c.path("mid")), mid, CLOSE);
    }

    @ParameterizedTest
    @MethodSource("refused")
    void lineThatMustBendIsRefused(JsonNode c) {
        FormulaFormatException e = assertThrows(FormulaFormatException.class, () -> FormulaFormat.read(board(c)));
        assertTrue(e.problems().getFirst().contains(c.path("problem").asString()), e.problems().toString());
    }

    @ParameterizedTest
    @MethodSource("points")
    void pointIsOnTheseFaces(JsonNode c) {
        FormulaDocument doc = FormulaFormat.read("""
                {"schemaVersion": 1, "objects": [%s], "nodes": [], "lines": []}""".formatted(object(c.path("object").asString())));
        assertEquals(strings(c.path("faces")), faces(doc.objectList().getFirst(), xyz(c.path("point"))));
    }
}
