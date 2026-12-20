package com.example.spellformula.engine;

import static com.example.spellformula.engine.GlyphType.BETA;
import static com.example.spellformula.engine.GlyphType.ETA;
import static com.example.spellformula.engine.GlyphType.PHI;
import static com.example.spellformula.engine.GlyphType.UPSILON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.spellformula.engine.Formula.Battery;
import com.example.spellformula.engine.Formula.Glyph;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Scenarios from bible/tests, run against the provisional physics. */
class SimulatorTest {

    private static final Physics PHYSICS = new Physics();
    private static final Battery BATTERY = new Battery(0, 0, 1_000_000, 100, 0);

    private static Glyph glyph(GlyphType type, double x) {
        return new Glyph(type, x, 0, 1);
    }

    private static Report run(Battery battery, Glyph... glyphs) {
        return Simulator.simulate(new Formula("test", battery, List.of(glyphs)), PHYSICS);
    }

    private static Report run(Glyph... glyphs) {
        return run(BATTERY, glyphs);
    }

    /** Distance in cents from a pitch to the nearest octave of a note. */
    private static double distanceTo(Note note, double cents) {
        return Math.abs(cents - note.nearestOctave(cents));
    }

    private final Report chain = run(glyph(UPSILON, 1), glyph(BETA, 2), glyph(ETA, 3));

    // bible/tests/resonance.md

    @Test
    void aChainHasOneResonance() {
        assertFalse(chain.silent());
        assertNotNull(chain.resonanceHz());
        Report again = run(glyph(UPSILON, 1), glyph(BETA, 2), glyph(ETA, 3));
        assertEquals(chain.resonanceHz(), again.resonanceHz());
    }

    @Test
    void orderChangesTheResonance() {
        Report reordered = run(glyph(BETA, 1), glyph(UPSILON, 2), glyph(ETA, 3));
        assertNotEquals(chain.resonanceCents(), reordered.resonanceCents(), 0.5);
    }

    @Test
    void spacingChangesTheResonance() {
        Report spaced = run(glyph(UPSILON, 1), glyph(BETA, 8), glyph(ETA, 9));
        assertNotEquals(chain.resonanceCents(), spaced.resonanceCents(), 0.5);
    }

    @Test
    void aLouderGlyphPullsHarder() {
        Report louder = run(glyph(UPSILON, 1), new Glyph(BETA, 2, 0, 3), glyph(ETA, 3));
        assertTrue(distanceTo(Note.C_SHARP, louder.resonanceCents()) < distanceTo(Note.C_SHARP, chain.resonanceCents()),
                "resonance should move toward C♯");
    }

    @Test
    void addingGlyphsTunesTheResonance() {
        Report before = run(glyph(UPSILON, 1), glyph(PHI, 2));
        assertTrue(before.resonanceHz() > 440 && before.resonanceHz() < 466.2, "starts between 440 and 466");
        Report after = run(glyph(UPSILON, 1), glyph(PHI, 2), glyph(UPSILON, 3), glyph(UPSILON, 4));
        assertTrue(Math.abs(after.resonanceHz() - 440) < Math.abs(before.resonanceHz() - 440), "moves toward 440");
        assertTrue(after.supply() > before.supply(), "uses more mana");
    }

    // bible/tests/law-1-conservation.md

    @Test
    void manaIsConserved() {
        assertTrue(chain.conservationOk());
        assertEquals(chain.supply(), chain.glyphWork() + chain.lineLoss() + chain.leftover(), 1e-9);
    }

    // bible/tests/law-4-wear.md

    @Test
    void moreManaCausesMoreWear() {
        Report starved = run(new Battery(0, 0, 1_000_000, 0.5, 0), glyph(UPSILON, 1));
        Report fed = run(glyph(UPSILON, 1));
        assertTrue(fed.glyphs().get(0).manaIn() > starved.glyphs().get(0).manaIn());
        assertTrue(fed.glyphs().get(0).wearRate() > starved.glyphs().get(0).wearRate());
    }

    @Test
    void aPatternOnAnEmptyBatteryDoesNothing() {
        Report empty = run(new Battery(0, 0, 0, 100, 0), glyph(UPSILON, 1), glyph(BETA, 2));
        assertTrue(empty.silent());
        assertEquals(0, empty.supply());
        empty.glyphs().forEach(g -> assertEquals(0, g.wearRate()));
    }

    // Workbench arrows: each glyph's push points from the resonance toward its own note.
    @Test
    void aGlyphPushesTheResonanceTowardItsNote() {
        for (Report.GlyphResult g : chain.glyphs()) {
            double towardNote = g.humCentsOff() == null ? 0 : -g.detuneCents();
            assertNotNull(g.pushCents());
            if (Math.abs(towardNote) > 0.5) {
                assertEquals(Math.signum(towardNote), Math.signum(g.pushCents()), "glyph #" + (g.index() + 1));
            }
        }
    }
}
