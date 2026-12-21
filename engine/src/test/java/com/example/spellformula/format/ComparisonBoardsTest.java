package com.example.spellformula.format;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.spellformula.engine.Physics;
import com.example.spellformula.engine.Report.Candidate;
import com.example.spellformula.engine.Report.PieceResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The comparison boards among the UI's examples hold the simulator's test cases side by side. Each
 * case must sound the same there as alone. If the cases or comparisons.json changed, rebuild the
 * boards: {@code cd ui && npm run gen:comparisons}.
 */
class ComparisonBoardsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Path EXAMPLES = Path.of("../ui/src/static/examples");
    private static final Physics PHYSICS = new Physics();

    private static JsonNode resource(String path) throws IOException {
        try (var in = ComparisonBoardsTest.class.getResourceAsStream(path)) {
            return JSON.readTree(in.readAllBytes());
        }
    }

    @Test
    void everyCircuitSoundsAsItDoesAlone() throws IOException {
        Map<String, JsonNode> cases = new HashMap<>();
        for (JsonNode c : resource("/sheet-cases.json")) {
            cases.put(c.path("formula").path("name").asString(), c.path("formula"));
        }
        Set<String> unused = new HashSet<>(cases.keySet());
        for (JsonNode comparison : resource("/comparisons.json")) {
            String file = comparison.path("file").asString();
            FormulaDocument board = FormulaFormat.read(Files.readString(EXAMPLES.resolve(file)));
            List<PieceResult> pieces = BoardSimulator.simulate(board, PHYSICS).pieces();
            assertEquals(comparison.path("circuits").size(), pieces.stream().filter(PieceResult::battery).count(), file);
            for (JsonNode circuit : comparison.path("circuits")) {
                String label = circuit.path("label").asString();
                FormulaDocument alone;
                if (circuit.has("paths")) {
                    alone = takenOut(board, label);
                } else if (circuit.has("fixture")) {
                    alone = FormulaFormat.read(resource("/fixtures/" + circuit.path("fixture").asString() + ".json"));
                } else {
                    alone = FormulaFormat.read(cases.get(circuit.path("case").asString()));
                    unused.remove(circuit.path("case").asString());
                }
                assertSame(file + " " + label, BoardSimulator.simulate(alone, PHYSICS).pieces(),
                        pieces.stream().filter(p -> p.source().equals(label)).toList());
            }
        }
        assertEquals(Set.of(), unused, "sheet cases on no comparison board");
    }

    /** One circuit from a board, moved so its battery is at the origin. */
    private static FormulaDocument takenOut(FormulaDocument board, String battery) {
        FormulaDocument circuit = BoardSimulator.circuits(board, PHYSICS).stream()
                .filter(c -> c.nodes().stream().anyMatch(n -> n.id().equals(battery))).findFirst().orElseThrow();
        var origin = circuit.nodes().stream().filter(n -> n.id().equals(battery)).findFirst().orElseThrow().position();
        java.util.function.UnaryOperator<FormulaDocument.Position> move = p -> new FormulaDocument.Position(
                p.x() - origin.x(), p.y() - origin.y(), p.z() - origin.z());
        return new FormulaDocument(1, battery, circuit.nodes().stream().map(n -> new FormulaDocument.Node(n.id(), n.kind(),
                n.glyph(), n.size(), n.tuner(), move.apply(n.position()), n.on())).toList(), circuit.lines(),
                circuit.objectList().stream().map(b -> new FormulaDocument.Body(b.id(), b.shape(), move.apply(b.position()),
                        b.width(), b.height(), b.depth(), b.radius(), b.length(), b.axis())).toList(), null);
    }

    /** The same up to rounding: where a formula sits on the board must not matter. */
    private static void assertSame(String where, List<PieceResult> alone, List<PieceResult> onBoard) {
        assertEquals(alone.size(), onBoard.size(), where);
        for (int p = 0; p < alone.size(); p++) {
            List<Candidate> want = alone.get(p).candidates(), got = onBoard.get(p).candidates();
            assertEquals(want.size(), got.size(), where + " piece " + p);
            for (int i = 0; i < want.size(); i++) {
                String which = where + " piece " + p + " candidate " + i;
                assertEquals(want.get(i).cents(), got.get(i).cents(), 1e-6, which + " cents");
                assertEquals(want.get(i).strength(), got.get(i).strength(), 1e-8, which + " strength");
            }
        }
    }
}
