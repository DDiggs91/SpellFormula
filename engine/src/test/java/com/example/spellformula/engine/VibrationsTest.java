package com.example.spellformula.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.spellformula.engine.Report.Candidate;
import com.example.spellformula.engine.Report.PieceResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The solver against the original one, on made-up formulas neither was tuned for. */
class VibrationsTest {

    private static final int FORMULAS = 40;

    @Test
    void agreesWithTheOriginalSolverOnRandomFormulas() {
        int compared = 0;
        for (int seed = 0; compared < FORMULAS; seed++) {
            assertTrue(seed < 20 * FORMULAS, "too few of the random formulas are allowed");
            Formula f = random(new Random(seed));
            Report expected;
            try {
                expected = OriginalSimulator.simulate(f, new Physics());
            } catch (IllegalArgumentException refused) {
                continue;   // lines cross or touch
            }
            compared++;
            assertSame("formula " + seed, expected, Simulator.simulate(f, new Physics()));
        }
    }

    private static void assertSame(String where, Report expected, Report actual) {
        for (int i = 0; i < expected.pieces().size(); i++) {
            PieceResult a = expected.pieces().get(i), b = actual.pieces().get(i);
            assertEquals(a.silent(), b.silent(), where + " piece " + i);
            assertEquals(a.candidates().size(), b.candidates().size(), where + " piece " + i);
            for (int c = 0; c < a.candidates().size(); c++) {
                Candidate x = a.candidates().get(c), y = b.candidates().get(c);
                String at = where + " piece " + i + " candidate " + c;
                assertEquals(x.cents(), y.cents(), 1e-3, at);
                assertEquals(x.strength(), y.strength(), 1e-5, at);
                assertEquals(x.drive(), y.drive(), 1e-5, at);
                assertEquals(x.loudness(), y.loudness(), 1e-5, at);
            }
        }
        for (int i = 0; i < expected.lines().size(); i++) {
            Double a = expected.lines().get(i).pushCents(), b = actual.lines().get(i).pushCents();
            assertEquals(a == null, b == null, where + " line " + i);
            if (a != null) assertEquals(a, b, 1e-2, where + " line " + i);
        }
    }

    /** One to four paths of random bends and glyphs, some in octave tuners; the first starts at the battery. */
    private static Formula random(Random r) {
        List<Formula.Node> nodes = new ArrayList<>();
        List<Formula.Line> lines = new ArrayList<>();
        int paths = 1 + r.nextInt(4);
        for (int p = 0; p < paths; p++) {
            double x = p == 0 ? 0 : 1, y = 1.6 * p, z = 0;
            int before = Formula.BATTERY;
            int count = 2 + r.nextInt(4);
            for (int i = 0; i < count; i++) {
                if (p == 0 || i > 0) {
                    x += 0.5 + 2 * r.nextDouble();
                    y += 0.8 * (r.nextDouble() - 0.5);
                    z += 0.5 * (r.nextDouble() - 0.5);
                }
                boolean glyph = i == 0 || r.nextInt(3) > 0;
                nodes.add(new Formula.Node("n" + nodes.size(), glyph ? Formula.Kind.GLYPH : Formula.Kind.JOINT,
                        glyph ? GlyphType.values()[r.nextInt(12)] : null, glyph ? 0.4 + 1.6 * r.nextDouble() : 0,
                        glyph && r.nextInt(4) == 0 ? (Integer) (1 + r.nextInt(6)) : null, x, y, z));
                int here = nodes.size() - 1;
                if (p == 0 || i > 0) lines.add(new Formula.Line(before, here));
                before = here;
            }
        }
        return new Formula("random", new Formula.Battery("battery", 0, 0), nodes, lines);
    }
}
