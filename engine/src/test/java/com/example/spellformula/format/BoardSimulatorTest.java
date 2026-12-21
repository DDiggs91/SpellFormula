package com.example.spellformula.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.spellformula.engine.Physics;
import com.example.spellformula.engine.Report;
import com.example.spellformula.format.FormulaDocument.Kind;
import com.example.spellformula.format.FormulaDocument.Line;
import com.example.spellformula.format.FormulaDocument.Node;
import com.example.spellformula.format.FormulaDocument.Position;
import java.util.List;
import org.junit.jupiter.api.Test;

class BoardSimulatorTest {

    private static final Physics PHYSICS = new Physics();

    private static Node node(String id, Kind kind, double x, double y) {
        return new Node(id, kind, null, null, new Position(x, y, 0));
    }

    /** Two batteries, each with a plain line of length 4, the second this far below the first. */
    private static FormulaDocument twoBatteries(double gap) {
        return new FormulaDocument(1, "two", List.of(
                node("b1", Kind.BATTERY, 0, 0), node("o1", Kind.OUTPUT, 4, 0),
                node("b2", Kind.BATTERY, 0, gap), node("o2", Kind.OUTPUT, 4, gap)),
                List.of(new Line("b2", "o2"), new Line("b1", "o1")));
    }

    @Test
    void batteriesOutOfReachAreSolvedSeparately() {
        Report report = BoardSimulator.simulate(twoBatteries(5), PHYSICS);
        assertEquals(List.of("b1", "b2"), report.pieces().stream().map(Report.PieceResult::source).toList());
        assertEquals(List.of(0, 1), report.pieces().stream().map(Report.PieceResult::index).toList());
        // Lines stay in the document's order, and point at the right piece.
        assertEquals(List.of("b2", "b1"), report.lines().stream().map(Report.LineResult::from).toList());
        assertEquals(List.of(1, 0), report.lines().stream().map(Report.LineResult::piece).toList());
    }

    @Test
    void batteriesWithinReachAreRefused() {
        FormulaFormatException e = assertThrows(FormulaFormatException.class,
                () -> BoardSimulator.simulate(twoBatteries(4.9), PHYSICS));
        assertTrue(e.getMessage().contains("b1 and b2"), e.getMessage());
    }

    @Test
    void aPathBetweenTwoBatteriesJoinsThem() {
        FormulaDocument apart = twoBatteries(8);
        List<Node> nodes = new java.util.ArrayList<>(apart.nodes());
        nodes.add(node("p", Kind.JOINT, 0, 4));
        nodes.add(node("q", Kind.JOINT, 4, 4));
        List<Line> lines = new java.util.ArrayList<>(apart.lines());
        lines.add(new Line("p", "q"));
        assertEquals(2, BoardSimulator.circuits(apart, PHYSICS).size());
        assertThrows(FormulaFormatException.class,
                () -> BoardSimulator.circuits(new FormulaDocument(1, "bridged", nodes, lines), PHYSICS));
    }

    @Test
    void distanceBetweenSegments() {
        assertEquals(0, BoardSimulator.distance(new double[] {0, 0, 0, 4, 0, 0}, new double[] {2, -1, 0, 2, 1, 0}), 1e-12);
        assertEquals(3, BoardSimulator.distance(new double[] {0, 0, 0, 4, 0, 0}, new double[] {2, 3, 0, 2, 9, 0}), 1e-12);
        assertEquals(5, BoardSimulator.distance(new double[] {0, 0, 0, 4, 0, 0}, new double[] {7, 4, 0, 9, 4, 0}), 1e-12);
        // Crossing from above but 2 apart in height; and skew lines whose closest points are inside both.
        assertEquals(2, BoardSimulator.distance(new double[] {0, 0, 0, 4, 0, 0}, new double[] {2, -1, 2, 2, 1, 2}), 1e-12);
        assertEquals(Math.sqrt(0.5), BoardSimulator.distance(new double[] {0, 0, 0, 4, 0, 0}, new double[] {1, -1, 0, 3, 1, 2}), 1e-12);
    }

    /** Two batteries, each with a plain line of length 4, the second this far above the first in z. */
    private static FormulaDocument stacked(double height) {
        return new FormulaDocument(1, "stacked", List.of(
                node("b1", Kind.BATTERY, 0, 0), node("o1", Kind.OUTPUT, 4, 0),
                new Node("b2", Kind.BATTERY, null, null, new Position(0, 0, height)),
                new Node("o2", Kind.OUTPUT, null, null, new Position(4, 0, height))),
                List.of(new Line("b1", "o1"), new Line("b2", "o2")));
    }

    @Test
    void theHumReachesAcrossHeightAsAcrossTheSheet() {
        assertEquals(2, BoardSimulator.circuits(stacked(5), PHYSICS).size());
        assertThrows(FormulaFormatException.class, () -> BoardSimulator.circuits(stacked(4.9), PHYSICS));
    }
}
