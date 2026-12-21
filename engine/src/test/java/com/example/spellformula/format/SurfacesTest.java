package com.example.spellformula.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.spellformula.engine.GlyphType;
import com.example.spellformula.engine.Physics;
import com.example.spellformula.engine.Report;
import com.example.spellformula.format.FormulaDocument.Axis;
import com.example.spellformula.format.FormulaDocument.Body;
import com.example.spellformula.format.FormulaDocument.Kind;
import com.example.spellformula.format.FormulaDocument.Line;
import com.example.spellformula.format.FormulaDocument.Node;
import com.example.spellformula.format.FormulaDocument.Position;
import java.util.List;
import org.junit.jupiter.api.Test;

class SurfacesTest {

    private static final Physics PHYSICS = new Physics();

    private static Node node(String id, Kind kind, double x, double y, double z, String on) {
        return new Node(id, kind, kind == Kind.GLYPH ? GlyphType.UPSILON : null, kind == Kind.GLYPH ? 1.0 : null, null,
                new Position(x, y, z), on);
    }

    /** A point on a staff of radius 1 standing along z at the origin, at this angle (radians) and height. */
    private static Node onStaff(String id, Kind kind, double angle, double z) {
        return node(id, kind, Math.cos(angle), Math.sin(angle), z, "staff");
    }

    private static final Body STAFF = Body.cylinder("staff", new Position(0, 0, 0), 1, 10, Axis.Z);

    /** Checks a document the way the loader does (round trip through JSON). */
    private static FormulaDocument read(FormulaDocument doc) {
        return FormulaFormat.read(FormulaFormat.write(doc));
    }

    @Test
    void aCurvedLineSoundsLikeAStraightLineOfTheSameLength() {
        // Battery, glyph 1 along, a bend 2.5 along, output 4 along: once straight, once wound round a staff.
        FormulaDocument straight = new FormulaDocument(1, "straight", List.of(
                node("b", Kind.BATTERY, 0, 0, 0, null), node("g", Kind.GLYPH, 1, 0, 0, null),
                node("j", Kind.JOINT, 2.5, 0, 0, null), node("o", Kind.OUTPUT, 4, 0, 0, null)),
                List.of(new Line("b", "g"), new Line("g", "j"), new Line("j", "o")));
        FormulaDocument wound = new FormulaDocument(1, "wound", List.of(
                onStaff("b", Kind.BATTERY, 0, 0), onStaff("g", Kind.GLYPH, 1, 0),
                onStaff("j", Kind.JOINT, 2.5, 0), onStaff("o", Kind.OUTPUT, 4, 0)),
                List.of(new Line("b", "g"), new Line("g", "j"), new Line("j", "o")), List.of(STAFF), null);
        Report a = BoardSimulator.simulate(straight, PHYSICS), b = BoardSimulator.simulate(read(wound), PHYSICS);
        assertEquals(a.resonanceCents(), b.resonanceCents(), 1e-6);
        assertEquals(a.pieces().getFirst().strength(), b.pieces().getFirst().strength(), 1e-9);
        assertEquals(1.5, b.lines().get(1).length(), 1e-12, "the line's length is measured round the staff");
    }

    @Test
    void aLineRoundAStaffCanRiseLikeAThread() {
        FormulaDocument doc = read(new FormulaDocument(1, "thread", List.of(
                onStaff("b", Kind.BATTERY, 0, 0), onStaff("o", Kind.OUTPUT, Math.PI / 2, 2)),
                List.of(new Line("b", "o")), List.of(STAFF), null));
        assertEquals(Math.hypot(Math.PI / 2, 2), BoardSimulator.simulate(doc, PHYSICS).lines().getFirst().length(), 1e-12);
    }

    @Test
    void aPointMustBeOnTheSurfaceItNames() {
        FormulaDocument off = new FormulaDocument(1, "off", List.of(node("b", Kind.BATTERY, 1.2, 0, 0, "staff")),
                List.of(), List.of(STAFF), null);
        FormulaFormatException e = assertThrows(FormulaFormatException.class, () -> read(off));
        assertEquals(List.of("Node b is not on the surface of staff (within 0.01)"), e.problems());
        FormulaDocument missing = new FormulaDocument(1, "missing", List.of(node("b", Kind.BATTERY, 1, 0, 0, "rod")),
                List.of());
        assertEquals(List.of("Node b is on object rod, which does not exist"),
                assertThrows(FormulaFormatException.class, () -> read(missing)).problems());
    }

    @Test
    void aLineMayNotCutThroughAnObject() {
        // A cube of side 2: from the top face straight to the front face cuts the corner off.
        Body cube = Body.box("cube", new Position(0, 0, 0), 2, 2, 2);
        List<Node> nodes = List.of(node("b", Kind.BATTERY, 0, 0, 1, "cube"), node("o", Kind.OUTPUT, 0, 1, 0, "cube"));
        FormulaFormatException e = assertThrows(FormulaFormatException.class, () -> read(new FormulaDocument(1, "cut",
                nodes, List.of(new Line("b", "o")), List.of(cube), null)));
        assertTrue(e.problems().getFirst().contains("would cut through cube"), e.problems().toString());
        // With a point on the edge between the faces it is fine.
        List<Node> bent = List.of(nodes.get(0), node("e", Kind.JOINT, 0, 1, 1, "cube"), nodes.get(1));
        read(new FormulaDocument(1, "bent", bent, List.of(new Line("b", "e"), new Line("e", "o")), List.of(cube), null));
    }

    @Test
    void oppositePointsNeedAPointBetweenThem() {
        Body ball = Body.sphere("ball", new Position(0, 0, 0), 2);
        FormulaFormatException e = assertThrows(FormulaFormatException.class, () -> read(new FormulaDocument(1, "opposite",
                List.of(node("b", Kind.BATTERY, 2, 0, 0, "ball"), node("o", Kind.OUTPUT, -2, 0, 0, "ball")),
                List.of(new Line("b", "o")), List.of(ball), null)));
        assertTrue(e.problems().getFirst().contains("opposite points of ball"), e.problems().toString());
        FormulaFormatException staff = assertThrows(FormulaFormatException.class, () -> read(new FormulaDocument(1, "staff",
                List.of(onStaff("b", Kind.BATTERY, 0, 0), onStaff("o", Kind.OUTPUT, Math.PI, 1)),
                List.of(new Line("b", "o")), List.of(STAFF), null)));
        assertTrue(staff.problems().getFirst().contains("opposite points of staff"), staff.problems().toString());
    }

    @Test
    void aLineAlongTheRimFollowsTheSide() {
        // Both ends on the staff's top rim: the line runs round the rim, not across the flat end.
        FormulaDocument doc = read(new FormulaDocument(1, "rim", List.of(
                onStaff("b", Kind.BATTERY, 0, 5), onStaff("o", Kind.OUTPUT, 2, 5)),
                List.of(new Line("b", "o")), List.of(STAFF), null));
        assertEquals(2, BoardSimulator.simulate(doc, PHYSICS).lines().getFirst().length(), 1e-12);
    }

    @Test
    void objectProblemsArePointedOut() {
        String json = """
                {"schemaVersion": 1, "nodes": [], "lines": [],
                 "objects": [{"id": "ball", "shape": "sphere", "position": {"x": 0, "y": 0, "z": 0}}]}""";
        FormulaFormatException e = assertThrows(FormulaFormatException.class, () -> FormulaFormat.read(json));
        assertEquals(List.of("/objects/0: required property 'radius' not found"), e.problems());
        FormulaDocument twice = new FormulaDocument(1, "twice", List.of(), List.of(),
                List.of(STAFF, Body.sphere("staff", new Position(5, 5, 5), 1)), null);
        assertEquals(List.of("Two objects have the id staff"),
                assertThrows(FormulaFormatException.class, () -> read(twice)).problems());
    }
}
