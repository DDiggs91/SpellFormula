package com.example.spellformula.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.example.spellformula.engine.Physics;
import com.example.spellformula.engine.Report;
import com.example.spellformula.engine.SolveLog;
import com.example.spellformula.format.BoardSimulator;
import com.example.spellformula.format.FormulaFormat;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Holds the solver to the original one's answers on the benchmark formulas. Circuit plate takes most
 * of a minute, so only the benchmark itself (tools/benchmark.sh) checks it.
 */
class SolverReferenceTest {

    @ParameterizedTest
    @ValueSource(strings = {"Alpha staff", "Lighthouse", "Orrery", "Portal gate", "Stepped temple", "Storm hammer",
            "Twin serpent staff"})
    void answersAsTheOriginalSolverDid(String name) throws IOException {
        SolveLog log = new SolveLog();
        Report report = BoardSimulator.simulate(FormulaFormat.read(
                Files.readString(Reference.FOLDER.resolve("formulas").resolve(name + ".json"))), new Physics(), log);
        assertEquals(List.of(), Reference.load(Reference.FOLDER, name).compare(Reference.of(log, report)).problems());
    }

    @Test
    void aMissedOrMovedVibrationIsNoticed() throws IOException {
        Reference right = Reference.load(Reference.FOLDER, "Alpha staff");
        List<Double> missing = new ArrayList<>(right.modes());
        missing.remove(7);
        assertFalse(right.compare(new Reference(missing, right.report())).same());
        List<Double> moved = new ArrayList<>(right.modes());
        moved.set(7, moved.get(7) * 1.00001);   // 0.017 cents
        assertFalse(right.compare(new Reference(moved, right.report())).same());
    }
}
