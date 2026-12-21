package com.example.spellformula.engine;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CurveTest {

    @Test
    void anArcFollowsTheGreatCircle() {
        Curve arc = new Curve.Arc(0, 0, 0);
        double[] a = {2, 0, 0}, b = {0, 2, 0};
        assertEquals(Math.PI, arc.length(a, b), 1e-12);
        assertArrayEquals(new double[] {Math.sqrt(2), Math.sqrt(2), 0}, arc.at(a, b, 0.5), 1e-12);
        assertEquals(91, Curve.polyline(arc, a, b).length, "one point a degree, ends included");
    }

    @Test
    void aHelixIsStraightOnTheUnrolledSide() {
        // A staff of radius 1 along x: angle 0 is +y, a quarter turn is +z.
        Curve helix = new Curve.Helix(0, 0, 0, 0);
        double[] a = {0, 1, 0}, b = {2, 0, 1};
        assertEquals(Math.hypot(Math.PI / 2, 2), helix.length(a, b), 1e-12);
        assertArrayEquals(new double[] {1, Math.cos(Math.PI / 4), Math.sin(Math.PI / 4)}, helix.at(a, b, 0.5), 1e-12);
    }

    @Test
    void aHelixTurnsTheShortWay() {
        Curve helix = new Curve.Helix(0, 0, 0, 2);   // along z
        double[] a = {Math.cos(Math.toRadians(170)), Math.sin(Math.toRadians(170)), 0};
        double[] b = {Math.cos(Math.toRadians(-170)), Math.sin(Math.toRadians(-170)), 0};
        assertEquals(Math.toRadians(20), helix.turn(a, b), 1e-12);
        assertArrayEquals(new double[] {-1, 0, 0}, helix.at(a, b, 0.5), 1e-12);
    }

    @Test
    void curvesThatCrossAreFoundDespiteSampling() {
        // Two great circles on a unit sphere crossing at (1, 0, 0).
        Curve arc = new Curve.Arc(0, 0, 0);
        double s = Math.sqrt(0.5);
        double[] a1 = {s, -s, 0}, b1 = {s, s, 0}, a2 = {s, 0, -s}, b2 = {s, 0, s};
        double gap = Curve.distance(Curve.polyline(arc, a1, b1), Curve.polyline(arc, a2, b2));
        assertEquals(true, gap < Curve.crossingSlack(arc, a1, b1) + Curve.crossingSlack(arc, a2, b2), "gap " + gap);
    }
}
