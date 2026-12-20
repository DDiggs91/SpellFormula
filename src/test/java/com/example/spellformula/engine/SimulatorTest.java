package com.example.spellformula.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.spellformula.engine.Formula.Line;
import com.example.spellformula.engine.Formula.Node;
import com.example.spellformula.engine.Report.Candidate;
import com.example.spellformula.engine.Report.PieceResult;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

class SimulatorTest {

    private static final Physics PHYSICS = new Physics();

    /**
     * sheet-cases.txt holds experiments/sheet.py's output for its CASES: the pattern, then for each
     * piece its top candidates as cents:strength:loudness (or "silent").
     */
    static Stream<String> cases() throws Exception {
        var in = Objects.requireNonNull(SimulatorTest.class.getResourceAsStream("/sheet-cases.txt"));
        try (var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return new ArrayList<>(reader.lines().filter(l -> !l.isBlank()).toList()).stream();
        }
    }

    @ParameterizedTest
    @MethodSource("cases")
    void reproducesTheSheetPrototype(String line) {
        String[] parts = line.split("\\|");
        Report report = Simulator.simulate(PatternNotation.parse(parts[0].trim()), PHYSICS);
        assertEquals(parts.length - 1, report.pieces().size(), "pieces");
        for (int c = 1; c < parts.length; c++) {
            PieceResult piece = report.pieces().get(c - 1);
            String expected = parts[c].trim();
            if (expected.equals("silent")) {
                assertTrue(piece.silent(), "piece " + (c - 1) + " should be silent");
                continue;
            }
            String[] want = expected.split(" ");
            List<Candidate> got = piece.candidates();
            assertEquals(want.length, got.size(), "candidates of piece " + (c - 1) + ": " + got);
            for (int i = 0; i < want.length; i++) {
                String[] v = want[i].split(":");
                double cents = Double.parseDouble(v[0]), strength = Double.parseDouble(v[1]), loud = Double.parseDouble(v[2]);
                Candidate g = got.get(i);
                String where = "piece " + (c - 1) + " candidate " + i;
                assertEquals(cents, g.cents(), 1e-3, where + " cents");
                assertEquals(strength, g.strength(), 1e-7 + 1e-5 * strength, where + " strength");
                assertEquals(loud, g.loudness(), 1e-9 + 1e-4 * loud, where + " loudness");
            }
        }
    }

    @Test
    void aSeparatePathBeyondReachIsSilentAndChangesNothing() {
        Report alone = Simulator.simulate(PatternNotation.parse("---a---a-"), PHYSICS);
        Report far = Simulator.simulate(PatternNotation.parse("---a---a-; a---a @ 3, 6"), PHYSICS);
        assertEquals(alone.resonanceCents(), far.resonanceCents(), 1e-9);
        assertTrue(far.pieces().get(1).silent());
    }

    @Test
    void aNearbyPathInTuneMakesAChord() {
        Report report = Simulator.simulate(PatternNotation.parse("---a---a-; a---a @ 3, 1"), PHYSICS);
        assertFalse(report.pieces().get(1).silent());
        assertNotNull(report.pieces().get(1).hz());
    }

    @Test
    void touchingOrCrossingLinesAreRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> Simulator.simulate(PatternNotation.parse("---a---a-; a---a @ 3, 0.1"), PHYSICS));
        Formula crossing = new Formula("x", new Formula.Battery(0, 0),
                List.of(Node.output(4, 0), Node.joint(2, -2), Node.joint(2, 2)),
                List.of(new Line(Formula.BATTERY, 0), new Line(1, 2)));
        assertThrows(IllegalArgumentException.class, () -> Simulator.simulate(crossing, PHYSICS));
    }

    @Test
    void aSplitHasAtMostThreeBranches() {
        Formula star = new Formula("star", new Formula.Battery(0, 0),
                List.of(Node.joint(1, 0), Node.output(2, 0), Node.output(1, 1), Node.output(1, -1), Node.output(1.7, 0.7)),
                List.of(new Line(-1, 0), new Line(0, 1), new Line(0, 2), new Line(0, 3), new Line(0, 4)));
        assertThrows(IllegalArgumentException.class, () -> Simulator.simulate(star, PHYSICS));
    }

    /** The push arrows are a first-order estimate: check them against actually changing the size. */
    @Test
    void glyphPushMatchesResizingTheGlyph() {
        Formula base = PatternNotation.parse("a---b-");
        Report report = Simulator.simulate(base, PHYSICS);
        for (Report.GlyphResult g : report.glyphs()) {
            double step = 0.01;
            double up = Simulator.simulate(resized(base, g.node(), 1 + step), PHYSICS).resonanceCents();
            double down = Simulator.simulate(resized(base, g.node(), 1 - step), PHYSICS).resonanceCents();
            double measured = (up - down) / (Math.log(1 + step) - Math.log(1 - step));
            assertEquals(measured, g.pushCents(), 0.02 * Math.abs(measured) + 0.05, "glyph " + g.node());
        }
    }

    private static Formula resized(Formula f, int node, double scale) {
        List<Node> nodes = new ArrayList<>(f.nodes());
        Node n = nodes.get(node);
        nodes.set(node, Node.glyph(n.type(), n.size() * scale, n.x(), n.y()));
        return new Formula(f.name(), f.battery(), nodes, f.lines());
    }
}
