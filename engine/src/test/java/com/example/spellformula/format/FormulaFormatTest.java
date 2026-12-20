package com.example.spellformula.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.spellformula.engine.Formula;
import com.example.spellformula.engine.GlyphType;
import java.util.List;
import org.junit.jupiter.api.Test;

class FormulaFormatTest {

    private static final String VALID = """
            {
              "schemaVersion": 1,
              "name": "two glyphs",
              "nodes": [
                {"id": "bat", "kind": "battery", "position": {"x": 0, "y": 0, "z": 0}},
                {"id": "g1", "kind": "glyph", "glyph": "UPSILON", "size": 1, "position": {"x": 1, "y": 0, "z": 0}},
                {"id": "j", "kind": "joint", "position": {"x": 3, "y": 0, "z": 0}},
                {"id": "g2", "kind": "glyph", "glyph": "BETA", "size": 2, "position": {"x": 5, "y": 0, "z": 0}},
                {"id": "out", "kind": "output", "position": {"x": 6, "y": 0, "z": 0}}
              ],
              "lines": [
                {"from": "bat", "to": "g1"}, {"from": "g1", "to": "j"}, {"from": "j", "to": "g2"},
                {"from": "g2", "to": "out"}
              ]
            }
            """;

    @Test
    void readsAndConvertsAValidFormula() {
        FormulaDocument doc = FormulaFormat.read(VALID);
        assertEquals("two glyphs", doc.name());
        assertEquals(5, doc.nodes().size());

        Formula f = FormulaFormat.toFormula(doc);
        assertEquals("bat", f.battery().id());
        assertEquals(List.of("g1", "j", "g2", "out"), f.nodes().stream().map(Formula.Node::id).toList());
        assertEquals(GlyphType.BETA, f.nodes().get(2).type());
        assertEquals(2.0, f.nodes().get(2).size());
        assertEquals(new Formula.Line(Formula.BATTERY, 0), f.lines().getFirst());
        assertEquals(new Formula.Line(2, 3), f.lines().getLast());
    }

    @Test
    void writingThenReadingGivesTheSameDocument() {
        FormulaDocument doc = FormulaFormat.read(VALID);
        String written = FormulaFormat.write(doc);
        assertEquals(doc, FormulaFormat.read(written));
        assertTrue(!written.contains("\"glyph\" : null") && !written.contains("\"size\" : null"), written);
    }

    @Test
    void anEditorSchemaPointerIsAllowed() {
        FormulaFormat.read(VALID.replaceFirst("\\{", "{\"\\$schema\": \"../schema/formula.schema.json\","));
    }

    @Test
    void refusesWhatIsNotJson() {
        FormulaFormatException e = assertThrows(FormulaFormatException.class, () -> FormulaFormat.read("{nodes"));
        assertTrue(e.getMessage().startsWith("Not valid JSON"), e.getMessage());
    }

    @Test
    void namesTheExactSchemaProblemInsideANode() {
        String noSize = VALID.replace("\"glyph\": \"BETA\", \"size\": 2,", "\"glyph\": \"BETA\",");
        FormulaFormatException e = assertThrows(FormulaFormatException.class, () -> FormulaFormat.read(noSize));
        assertEquals(1, e.problems().size(), e.problems().toString());
        assertTrue(e.problems().getFirst().equals("/nodes/3: required property 'size' not found"),
                e.problems().toString());
    }

    @Test
    void locatesNestedAndTopLevelProblems() {
        FormulaFormatException noZ = assertThrows(FormulaFormatException.class,
                () -> FormulaFormat.read(VALID.replace("\"x\": 3, \"y\": 0, \"z\": 0", "\"x\": 3, \"y\": 0")));
        assertEquals(List.of("/nodes/2/position: required property 'z' not found"), noZ.problems());
        FormulaFormatException noLines = assertThrows(FormulaFormatException.class,
                () -> FormulaFormat.read("{\"schemaVersion\": 1, \"nodes\": []}"));
        assertEquals(List.of("(top level): required property 'lines' not found"), noLines.problems());
    }

    @Test
    void anOctaveTunerReachesTheSimulatorAndSurvivesARoundTrip() {
        FormulaDocument doc = FormulaFormat.read(VALID.replace("\"size\": 1,", "\"size\": 1, \"tuner\": {\"octave\": 5},"));
        assertEquals(new FormulaDocument.Tuner(5), doc.nodes().get(1).tuner());
        assertEquals(doc, FormulaFormat.read(FormulaFormat.write(doc)));
        Formula f = FormulaFormat.toFormula(doc);
        assertEquals(5, f.nodes().get(0).tunerOctave());
        assertEquals(null, f.nodes().get(2).tunerOctave());
    }

    @Test
    void refusesSchemaBreaches() {
        for (String bad : List.of(
                VALID.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2"),
                VALID.replace("\"kind\": \"joint\"", "\"kind\": \"spring\""),
                VALID.replace("\"UPSILON\"", "\"OMEGA\""),
                VALID.replace("\"size\": 1,", "\"size\": 0,"),
                VALID.replace("\"x\": 3, \"y\": 0, \"z\": 0", "\"x\": 3, \"y\": 0"),
                VALID.replace("\"id\": \"j\"", "\"id\": \"has space\""),
                VALID.replace("\"name\"", "\"colour\""),
                VALID.replace("\"size\": 1,", "\"size\": 1, \"tuner\": {\"octave\": 9},"),
                VALID.replace("\"size\": 1,", "\"size\": 1, \"tuner\": {\"octave\": 4.5},"),
                VALID.replace("\"kind\": \"joint\",", "\"kind\": \"joint\", \"tuner\": {\"octave\": 4},"))) {
            assertThrows(FormulaFormatException.class, () -> FormulaFormat.read(bad), bad);
        }
    }

    @Test
    void refusesDuplicateIdsAndDanglingLines() {
        FormulaFormatException dup = assertThrows(FormulaFormatException.class,
                () -> FormulaFormat.read(VALID.replace("\"id\": \"j\"", "\"id\": \"g1\"")));
        assertTrue(dup.getMessage().contains("Two nodes have the id g1"), dup.getMessage());
        FormulaFormatException dangling = assertThrows(FormulaFormatException.class,
                () -> FormulaFormat.read(VALID.replace("{\"from\": \"g2\", \"to\": \"out\"}", "{\"from\": \"g2\", \"to\": \"nowhere\"}")));
        assertTrue(dangling.getMessage().contains("nowhere"), dangling.getMessage());
    }

    @Test
    void theSchemaAllowsHeightButTheSimulatorNeedsAFlatBoard() {
        FormulaDocument raised = FormulaFormat.read(VALID.replace("\"x\": 3, \"y\": 0, \"z\": 0", "\"x\": 3, \"y\": 0, \"z\": 1.5"));
        FormulaFormatException e = assertThrows(FormulaFormatException.class, () -> FormulaFormat.toFormula(raised));
        assertTrue(e.getMessage().contains("Node j is at z = 1.5"), e.getMessage());
    }

    @Test
    void theSchemaAllowsAnyNumberOfBatteriesButTheSimulatorNeedsOne() {
        FormulaDocument none = FormulaFormat.read(VALID
                .replace("{\"id\": \"bat\", \"kind\": \"battery\", \"position\": {\"x\": 0, \"y\": 0, \"z\": 0}},", "")
                .replace("{\"from\": \"bat\", \"to\": \"g1\"}, ", ""));
        assertThrows(FormulaFormatException.class, () -> FormulaFormat.toFormula(none));
        FormulaDocument two = FormulaFormat.read(VALID.replace("\"kind\": \"joint\"", "\"kind\": \"battery\""));
        assertThrows(FormulaFormatException.class, () -> FormulaFormat.toFormula(two));
    }
}
