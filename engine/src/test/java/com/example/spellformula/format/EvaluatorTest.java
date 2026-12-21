package com.example.spellformula.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.spellformula.engine.Physics;
import com.example.spellformula.format.Evaluator.CircuitEvaluation;
import com.example.spellformula.format.Evaluator.Evaluation;
import com.example.spellformula.format.Evaluator.NoteResult;
import com.example.spellformula.format.Evaluator.Status;
import com.example.spellformula.format.Evaluator.Target;
import com.example.spellformula.format.FormulaDocument.Intent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Grading formulas against their intent, using the comparison boards that carry one. */
class EvaluatorTest {

    private static final Path EXAMPLES = Path.of("../ui/src/static/examples");
    private static final Physics PHYSICS = new Physics();

    private static FormulaDocument board(String file) throws IOException {
        return FormulaFormat.read(Files.readString(EXAMPLES.resolve(file)));
    }

    private static CircuitEvaluation circuit(Evaluation ev, String battery) {
        return ev.circuits().stream().filter(c -> c.battery().equals(battery)).findFirst().orElseThrow();
    }

    private static double points(CircuitEvaluation c, String measure) {
        return c.measure(measure).points();
    }

    @Test
    void parsesNoteNames() {
        assertEquals(-800, Target.parse("C#4").centsOff(0) * -1, 1e-9);
        assertEquals(-800, Target.parse("C♯4").centsOff(0) * -1, 1e-9);
        assertEquals(-800, Target.parse("Db4").centsOff(0) * -1, 1e-9);
        assertEquals(-1000, Target.parse("Cb4").centsOff(0) * -1, 1e-9, "C flat 4 is B3");
        assertEquals(1200, Target.parse("A5").centsOff(2400), 1e-9);
        assertEquals(0, Target.parse("A").centsOff(2400), 1e-9, "without an octave, any octave counts");
        assertEquals(30, Target.parse("A").centsOff(-1170), 1e-9);
        assertThrows(FormulaFormatException.class, () -> Target.parse("H4"));
    }

    @Test
    void noIntentMeansNoEvaluation() throws IOException {
        assertNull(Evaluator.evaluate(board("compare-note.json"), PHYSICS));
    }

    @Test
    void intentSurvivesReadAndWrite() throws IOException {
        FormulaDocument doc = board("compare-chord-tuned-ace.json");
        assertEquals(List.of("A4", "C5", "E5"), doc.intent().notes());
        assertEquals(doc, FormulaFormat.read(FormulaFormat.write(doc)));
    }

    @Test
    void schemaChecksTheIntent() {
        String start = "{\"schemaVersion\": 1, \"nodes\": [], \"lines\": [], \"intent\": ";
        assertThrows(FormulaFormatException.class, () -> FormulaFormat.read(start + "{\"notes\": [\"H4\"]}}"));
        assertThrows(FormulaFormatException.class, () -> FormulaFormat.read(start + "{\"notes\": []}}"));
        assertThrows(FormulaFormatException.class, () -> FormulaFormat.read(start + "{\"minLoudness\": 0.5}}"));
        assertThrows(FormulaFormatException.class, () -> FormulaFormat.read(start + "{\"notes\": [\"A\"], \"tempo\": 1}}"));
        assertNotNull(FormulaFormat.read(start + "{\"notes\": [\"A4\", \"Bb\"], \"minLoudness\": 0.2,"
                + " \"maxWidth\": 5, \"minLifetimeHours\": 10, \"maxBatteryOutput\": 2, \"minEfficiency\": 1}}").intent());
    }

    @Test
    void closerNotesEarnMorePoints() throws IOException {
        double half = PHYSICS.get("eval.halfPointsCents");
        for (String file : List.of("compare-chord-fix-e.json", "compare-chord-firmness.json", "compare-tuner-layout.json")) {
            for (CircuitEvaluation c : Evaluator.evaluate(board(file), PHYSICS).circuits()) {
                for (NoteResult n : c.notes()) {
                    assertEquals(1 / (1 + Math.pow(n.centsOff() / half, 2)), n.points(), 1e-3, file + " " + n);
                }
            }
        }
        CircuitEvaluation suits = circuit(Evaluator.evaluate(board("compare-tuner-layout.json"), PHYSICS), "suits-A4");
        CircuitEvaluation not = circuit(Evaluator.evaluate(board("compare-tuner-layout.json"), PHYSICS), "does-not");
        assertTrue(points(suits, Evaluator.ACCURACY) > points(not, Evaluator.ACCURACY));
        assertTrue(points(not, Evaluator.ACCURACY) > 0.1, "7 cents off is not a fail, just fewer points");
    }

    @Test
    void wellTunedChordsAreInTune() throws IOException {
        for (String file : List.of("compare-chord-tuned-octave.json", "compare-chord-tuned-ace.json",
                "compare-chord-tuned-cegc.json")) {
            CircuitEvaluation c = Evaluator.evaluate(board(file), PHYSICS).circuits().getFirst();
            assertTrue(points(c, Evaluator.ACCURACY) > 0.999, file);
            assertEquals(1.0, points(c, Evaluator.UNWANTED), 1e-9, file);
            assertTrue(c.notes().stream().allMatch(n -> n.piece() != null), file);
        }
    }

    @Test
    void tunersTradeBalanceForMargin() throws IOException {
        Evaluation ev = Evaluator.evaluate(board("compare-tuner-chord.json"), PHYSICS);
        CircuitEvaluation plain = circuit(ev, "plain");
        CircuitEvaluation tuned = circuit(ev, "tuned");
        assertTrue(points(tuned, Evaluator.MARGIN) > points(plain, Evaluator.MARGIN));
        assertTrue(points(plain, Evaluator.BALANCE) > points(tuned, Evaluator.BALANCE), "the tuned E4 is faint");
        assertTrue(tuned.measure(Evaluator.GLYPH_WEAR).value() > plain.measure(Evaluator.GLYPH_WEAR).value());
    }

    @Test
    void theWrongOctaveIsOffByOctaves() throws IOException {
        Evaluation ev = Evaluator.evaluate(board("compare-tuner-or-not.json"), PHYSICS);
        assertTrue(points(circuit(ev, "plain"), Evaluator.ACCURACY) < 0.01);
        assertTrue(points(circuit(ev, "tuned-4"), Evaluator.ACCURACY) > 0.99);
    }

    @Test
    void anExtraPathIsAnUnwantedNote() throws IOException {
        Evaluation ev = Evaluator.evaluate(board("compare-chord-pass-along.json"), PHYSICS);
        assertEquals(1.0, circuit(ev, "through-Csharp").measure(Evaluator.UNWANTED).value());
        assertTrue(points(circuit(ev, "through-Csharp"), Evaluator.UNWANTED) < 1);
        assertEquals(0.0, circuit(ev, "without-Csharp").measure(Evaluator.UNWANTED).value());
    }

    @Test
    void aMissingNoteEarnsNothing() throws IOException {
        FormulaDocument one = board("compare-tuner-or-not.json");
        FormulaDocument asked = new FormulaDocument(1, "two notes", one.nodes(), one.lines(),
                new Intent(List.of("A4", "E5")));
        CircuitEvaluation c = circuit(Evaluator.evaluate(asked, PHYSICS), "tuned-4");
        NoteResult missing = c.notes().get(1);
        assertNull(missing.piece());
        assertEquals(0, missing.points());
        assertEquals(0.5, points(c, Evaluator.ACCURACY), 0.01);
    }

    @Test
    void targetsAreGradedOrReportedAsNotModelled() throws IOException {
        FormulaDocument one = board("compare-tuner-or-not.json");
        FormulaDocument asked = new FormulaDocument(1, "targets", one.nodes(), one.lines(),
                new Intent(List.of("A4"), 0.5, 1.0, null, null, 2.0, 100.0, 3.0));
        CircuitEvaluation c = circuit(Evaluator.evaluate(asked, PHYSICS), "tuned-4");
        assertEquals(0.5, c.measure(Evaluator.LOUDNESS).target());
        assertEquals(Status.GRADED, c.measure(Evaluator.WIDTH).status());
        assertTrue(points(c, Evaluator.WIDTH) < 1, "the circuit is wider than 1");
        assertEquals(Status.REPORTED, c.measure(Evaluator.HEIGHT).status());
        assertEquals(Status.NOT_MODELLED, c.measure(Evaluator.LIFETIME).status());
        assertEquals(100.0, c.measure(Evaluator.LIFETIME).target());
        assertNull(c.measure(Evaluator.LIFETIME).points());
        assertEquals(3.0, c.measure(Evaluator.BATTERY_OUTPUT).target());
        assertEquals(2.0, c.measure(Evaluator.EFFICIENCY).target());
    }

    @Test
    void depthIsListedOnlyOffTheFlatSheetOrWhenAsked() throws IOException {
        FormulaDocument one = board("compare-tuner-or-not.json");
        CircuitEvaluation flat = circuit(Evaluator.evaluate(new FormulaDocument(1, "flat", one.nodes(), one.lines(),
                new Intent(List.of("A4"))), PHYSICS), "tuned-4");
        assertTrue(flat.measures().stream().noneMatch(m -> m.name().equals(Evaluator.DEPTH)));
        CircuitEvaluation asked = circuit(Evaluator.evaluate(new FormulaDocument(1, "asked", one.nodes(), one.lines(),
                new Intent(List.of("A4"), null, null, null, 1.0, null, null, null)), PHYSICS), "tuned-4");
        assertEquals(Status.GRADED, asked.measure(Evaluator.DEPTH).status());
        assertEquals(1.0, points(asked, Evaluator.DEPTH));
    }
}
