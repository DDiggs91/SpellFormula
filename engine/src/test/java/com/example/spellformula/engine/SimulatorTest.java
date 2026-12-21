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
import com.example.spellformula.format.FormulaFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SimulatorTest {

    private static final Physics PHYSICS = new Physics();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * sheet-cases.json holds recorded reference results. Each case is a
     * formula and, for each piece, its top candidates or "silent".
     */
    private static JsonNode sheetCases() {
        return JSON.readTree(resource("/sheet-cases.json"));
    }

    static Stream<Named<JsonNode>> cases() {
        List<Named<JsonNode>> out = new ArrayList<>();
        for (JsonNode c : sheetCases()) {
            out.add(Named.of(c.path("formula").path("name").asString(), c));
        }
        return out.stream();
    }

    /** The formula of the sheet case with this name. */
    private static Formula sheetCase(String name) {
        for (JsonNode c : sheetCases()) {
            if (c.path("formula").path("name").asString().equals(name)) {
                return FormulaFormat.toFormula(FormulaFormat.read(c.path("formula")));
            }
        }
        throw new IllegalArgumentException("No sheet case " + name);
    }

    private static Formula fixture(String name) {
        return FormulaFormat.toFormula(FormulaFormat.read(resource("/fixtures/" + name + ".json")));
    }

    private static String resource(String path) {
        try (InputStream in = Objects.requireNonNull(SimulatorTest.class.getResourceAsStream(path), path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @ParameterizedTest
    @MethodSource("cases")
    void reproducesTheSheetPrototype(JsonNode c) {
        Report report = Simulator.simulate(FormulaFormat.toFormula(FormulaFormat.read(c.path("formula"))), PHYSICS);
        JsonNode pieces = c.path("pieces");
        assertEquals(pieces.size(), report.pieces().size(), "pieces");
        for (int p = 0; p < pieces.size(); p++) {
            PieceResult piece = report.pieces().get(p);
            JsonNode expected = pieces.get(p);
            if (expected.path("silent").asBoolean(false)) {
                assertTrue(piece.silent(), "piece " + p + " should be silent");
                continue;
            }
            JsonNode want = expected.path("candidates");
            List<Candidate> got = piece.candidates();
            assertEquals(want.size(), got.size(), "candidates of piece " + p + ": " + got);
            for (int i = 0; i < want.size(); i++) {
                double cents = want.get(i).path("cents").asDouble();
                double strength = want.get(i).path("strength").asDouble();
                double loud = want.get(i).path("loudness").asDouble();
                Candidate g = got.get(i);
                String where = "piece " + p + " candidate " + i;
                assertEquals(cents, g.cents(), 1e-3, where + " cents");
                assertEquals(strength, g.strength(), 1e-7 + 1e-5 * strength, where + " strength");
                assertEquals(loud, g.loudness(), 1e-9 + 1e-4 * loud, where + " loudness");
            }
        }
    }

    /** The formula turned about a tilted axis and moved, so every point leaves the flat sheet. */
    private static Formula turned(Formula f) {
        double[] axis = {1, 2, 3};
        double norm = Math.sqrt(14), angle = 0.7, c = Math.cos(angle), s = Math.sin(angle);
        double x = axis[0] / norm, y = axis[1] / norm, z = axis[2] / norm;
        double[][] r = {
            {c + x * x * (1 - c), x * y * (1 - c) - z * s, x * z * (1 - c) + y * s},
            {y * x * (1 - c) + z * s, c + y * y * (1 - c), y * z * (1 - c) - x * s},
            {z * x * (1 - c) - y * s, z * y * (1 - c) + x * s, c + z * z * (1 - c)}};
        double[] shift = {0.3, -1.2, 2.5};
        java.util.function.Function<double[], double[]> move = p -> new double[] {
            r[0][0] * p[0] + r[0][1] * p[1] + r[0][2] * p[2] + shift[0],
            r[1][0] * p[0] + r[1][1] * p[1] + r[1][2] * p[2] + shift[1],
            r[2][0] * p[0] + r[2][1] * p[1] + r[2][2] * p[2] + shift[2]};
        double[] b = move.apply(new double[] {f.battery().x(), f.battery().y(), f.battery().z()});
        List<Node> nodes = f.nodes().stream().map(n -> {
            double[] p = move.apply(new double[] {n.x(), n.y(), n.z()});
            return new Node(n.id(), n.kind(), n.type(), n.size(), n.tunerOctave(), p[0], p[1], p[2]);
        }).toList();
        return new Formula(f.name(), new Formula.Battery(f.battery().id(), b[0], b[1], b[2]), nodes, f.lines());
    }

    @ParameterizedTest
    @MethodSource("cases")
    void soundsTheSameTurnedAndMovedIn3D(JsonNode c) {
        Formula flat = FormulaFormat.toFormula(FormulaFormat.read(c.path("formula")));
        Report want = Simulator.simulate(flat, PHYSICS), got = Simulator.simulate(turned(flat), PHYSICS);
        assertEquals(want.pieces().size(), got.pieces().size(), "pieces");
        for (int p = 0; p < want.pieces().size(); p++) {
            PieceResult a = want.pieces().get(p), b = got.pieces().get(p);
            assertEquals(a.silent(), b.silent(), "piece " + p + " silent");
            assertEquals(a.candidates().size(), b.candidates().size(), "candidates of piece " + p);
            for (int i = 0; i < a.candidates().size(); i++) {
                Candidate x = a.candidates().get(i), y = b.candidates().get(i);
                String where = "piece " + p + " candidate " + i;
                assertEquals(x.cents(), y.cents(), 1e-6, where + " cents");
                assertEquals(x.strength(), y.strength(), 1e-9 + 1e-6 * x.strength(), where + " strength");
                assertEquals(x.loudness(), y.loudness(), 1e-9 + 1e-6 * x.loudness(), where + " loudness");
            }
        }
        for (int l = 0; l < want.lines().size(); l++) {
            assertEquals(want.lines().get(l).length(), got.lines().get(l).length(), 1e-9, "line " + l + " length");
        }
    }

    @Test
    void aLinePassingOverAnotherMustClearTheTouchDistance() {
        // Seen from above the two lines cross; in 3D the second passes over the first at height h.
        java.util.function.DoubleFunction<Formula> over = h -> new Formula("over", new Formula.Battery("battery", 0, 0),
                List.of(Node.output("o", 4, 0), new Node("p", Formula.Kind.GLYPH, GlyphType.UPSILON, 1, null, 2, -2, h),
                        new Node("q", Formula.Kind.JOINT, null, 0, null, 2, 2, h)),
                List.of(new Line(Formula.BATTERY, 0), new Line(1, 2)));
        assertNotNull(Simulator.simulate(over.apply(1), PHYSICS).resonanceHz());
        IllegalArgumentException touching = assertThrows(IllegalArgumentException.class,
                () -> Simulator.simulate(over.apply(0.1), PHYSICS));
        assertTrue(touching.getMessage().contains("touch"), touching.getMessage());
        IllegalArgumentException crossing = assertThrows(IllegalArgumentException.class,
                () -> Simulator.simulate(over.apply(0), PHYSICS));
        assertTrue(crossing.getMessage().contains("cross"), crossing.getMessage());
    }

    /** A plain battery line with an A glyph, and a loose square of side 2 at (x, y) with glyphs at the given corners. */
    private static Formula beside(double x, double y, boolean closed, GlyphType... corners) {
        List<Node> nodes = new ArrayList<>(List.of(Node.glyph("a", GlyphType.UPSILON, 1, 1.5, 0), Node.output("o", 4, 0)));
        List<Line> lines = new ArrayList<>(List.of(new Line(Formula.BATTERY, 0), new Line(0, 1)));
        double[][] at = {{x, y}, {x + 2, y}, {x + 2, y + 2}, {x, y + 2}};
        for (int i = 0; i < 4; i++) {
            GlyphType t = i < corners.length ? corners[i] : null;
            nodes.add(t == null ? Node.joint("c" + i, at[i][0], at[i][1]) : Node.glyph("c" + i, t, 1, at[i][0], at[i][1]));
            if (i > 0) lines.add(new Line(1 + i, 2 + i));
        }
        if (closed) lines.add(new Line(5, 2));
        return new Formula("beside", new Formula.Battery("battery", 0, 0), nodes, lines);
    }

    @Test
    void aSeparatePathNeedsAGlyph() {
        for (boolean closed : new boolean[] {false, true}) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> Simulator.simulate(beside(0, 1, closed), PHYSICS));
            assertTrue(e.getMessage().contains("no glyph"), e.getMessage());
            assertFalse(Simulator.simulate(beside(0, 1, closed, GlyphType.UPSILON), PHYSICS).pieces().get(1).silent());
        }
    }

    @Test
    void aRingOutOfReachIsSilentLikeAnOpenPath() {
        for (boolean closed : new boolean[] {false, true}) {
            Report report = Simulator.simulate(beside(0, 10, closed, GlyphType.UPSILON), PHYSICS);
            assertTrue(report.pieces().get(1).silent(), (closed ? "ring" : "open path") + ": " + report.pieces().get(1));
        }
    }

    @Test
    void aSeparatePathBeyondReachIsSilentAndChangesNothing() {
        Report alone = Simulator.simulate(sheetCase("---a---a-"), PHYSICS);
        Report far = Simulator.simulate(fixture("beyond-reach"), PHYSICS);
        assertEquals(alone.resonanceCents(), far.resonanceCents(), 1e-9);
        assertTrue(far.pieces().get(1).silent());
    }

    @Test
    void aNearbyPathInTuneMakesAChord() {
        Report report = Simulator.simulate(sheetCase("---a---a-; a---a @ 3, 1"), PHYSICS);
        assertFalse(report.pieces().get(1).silent());
        assertNotNull(report.pieces().get(1).hz());
    }

    @Test
    void touchingOrCrossingLinesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> Simulator.simulate(fixture("touching"), PHYSICS));
        Formula crossing = new Formula("x", new Formula.Battery("battery", 0, 0),
                List.of(Node.output("out", 4, 0), Node.joint("a", 2, -2), Node.joint("b", 2, 2)),
                List.of(new Line(Formula.BATTERY, 0), new Line(1, 2)));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Simulator.simulate(crossing, PHYSICS));
        assertTrue(e.getMessage().contains("battery–out") && e.getMessage().contains("a–b"), e.getMessage());
    }

    @Test
    void aSplitHasAtMostThreeBranches() {
        Formula star = new Formula("star", new Formula.Battery("battery", 0, 0),
                List.of(Node.joint("j", 1, 0), Node.output("o1", 2, 0), Node.output("o2", 1, 1),
                        Node.output("o3", 1, -1), Node.output("o4", 1.7, 0.7)),
                List.of(new Line(-1, 0), new Line(0, 1), new Line(0, 2), new Line(0, 3), new Line(0, 4)));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Simulator.simulate(star, PHYSICS));
        assertTrue(e.getMessage().startsWith("Node j "), e.getMessage());
    }

    @Test
    void resultsNameNodesById() {
        Report report = Simulator.simulate(sheetCase("a---b-"), PHYSICS);
        assertEquals(List.of("n1", "n2"), report.glyphs().stream().map(Report.GlyphResult::node).toList());
        assertEquals("battery", report.lines().getFirst().from());
        assertEquals("n1", report.lines().getFirst().to());
    }

    /** The push arrows are a first-order estimate: check them against actually changing the size. */
    @Test
    void glyphPushMatchesResizingTheGlyph() {
        Formula base = sheetCase("a---b-");
        Report report = Simulator.simulate(base, PHYSICS);
        for (Report.GlyphResult g : report.glyphs()) {
            double step = 0.01;
            double up = Simulator.simulate(resized(base, g.node(), 1 + step), PHYSICS).resonanceCents();
            double down = Simulator.simulate(resized(base, g.node(), 1 - step), PHYSICS).resonanceCents();
            double measured = (up - down) / (Math.log(1 + step) - Math.log(1 - step));
            assertEquals(measured, g.pushCents(), 0.02 * Math.abs(measured) + 0.05, "glyph " + g.node());
        }
    }

    /** Every glyph of a formula wrapped in an octave tuner for the given octave. */
    private static Formula tuned(Formula f, int octave) {
        List<Node> nodes = f.nodes().stream()
                .map(n -> n.isGlyph() ? Node.glyph(n.id(), n.type(), n.size(), octave, n.x(), n.y()) : n).toList();
        return new Formula(f.name(), f.battery(), nodes, f.lines());
    }

    @Test
    void anOctaveTunerHoldsItsGlyphsToOneOctave() {
        Formula plain = sheetCase("a---a-");
        double plainPitch = Simulator.simulate(plain, PHYSICS).resonanceCents();
        assertTrue(Math.abs(plainPitch) > 600, "the plain formula should sound outside octave 4: " + plainPitch);
        Report report = Simulator.simulate(tuned(plain, 4), PHYSICS);
        for (Candidate c : report.pieces().getFirst().candidates()) {
            assertTrue(Math.abs(c.cents()) <= 600, "A in octave 4 allows only -600 to 600 cents: " + c.cents());
        }
        for (Report.GlyphResult g : report.glyphs()) {
            assertEquals(4, g.tunerOctave());
            assertEquals(PHYSICS.get("tuner.wear"), g.wear());
        }
        Simulator.simulate(plain, PHYSICS).glyphs().forEach(g -> assertEquals(1.0, g.wear()));
    }

    @Test
    void loudnessBalancesTheBatteryAgainstTheLeak() {
        Formula chord = sheetCase("---a---a-; a---a @ 3, 1");
        Physics noLeak = new Physics().set("hum.leak", 0);
        for (PieceResult piece : Simulator.simulate(chord, noLeak).pieces()) {
            assertEquals(piece.share(), piece.loudness(), 1e-12, "with no leak, loudness is share");
        }
        double leak = PHYSICS.get("hum.leak");
        for (PieceResult piece : Simulator.simulate(chord, PHYSICS).pieces()) {
            Candidate c = piece.candidates().getFirst();
            assertEquals(c.share() * c.drive() / (c.drive() + leak), piece.loudness(), 1e-12);
        }
    }

    private static Formula resized(Formula f, String id, double scale) {
        List<Node> nodes = new ArrayList<>(f.nodes());
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            if (n.id().equals(id)) {
                nodes.set(i, Node.glyph(n.id(), n.type(), n.size() * scale, n.tunerOctave(), n.x(), n.y()));
            }
        }
        return new Formula(f.name(), f.battery(), nodes, f.lines());
    }
}
