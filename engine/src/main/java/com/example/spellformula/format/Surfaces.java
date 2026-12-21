package com.example.spellformula.format;

import com.example.spellformula.engine.Curve;
import com.example.spellformula.format.FormulaDocument.Body;
import com.example.spellformula.format.FormulaDocument.Line;
import com.example.spellformula.format.FormulaDocument.Node;
import com.example.spellformula.format.FormulaDocument.Position;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Objects and the lines carved on them. A point's {@code on} names an object; the point must lie on its
 * surface. A line between two points on the same object must stay on one of its faces: on a flat face it
 * is straight, on a sphere it follows the great circle and on a cylinder's side it winds round the short
 * way. Lines between points not on one object are straight.
 */
public final class Surfaces {

    /** How far a point may be from the surface it is said to be on. */
    public static final double TOLERANCE = 0.01;

    private static final String SPHERE = "sphere", SIDE = "side";

    private Surfaces() {}

    /** Checks every point that names an object, and every line between two points on one object. */
    static void check(FormulaDocument doc) {
        List<String> problems = new ArrayList<>();
        resolve(doc, problems);
        if (!problems.isEmpty()) {
            throw new FormulaFormatException("The formula does not fit its objects", problems);
        }
    }

    /** The curve each line follows, by line index (null for a straight line). Assumes {@link #check} passed. */
    public static Curve[] curves(FormulaDocument doc) {
        List<String> problems = new ArrayList<>();
        Curve[] curves = resolve(doc, problems);
        if (!problems.isEmpty()) {
            throw new FormulaFormatException("The formula does not fit its objects", problems);
        }
        return curves;
    }

    private static Curve[] resolve(FormulaDocument doc, List<String> problems) {
        Map<String, Body> bodies = new HashMap<>();
        for (Body b : doc.objectList()) {
            if (bodies.put(b.id(), b) != null) problems.add("Two objects have the id " + b.id());
        }
        Map<String, Node> nodes = new HashMap<>();
        Map<String, Set<String>> faces = new HashMap<>();
        for (Node n : doc.nodes()) {
            nodes.put(n.id(), n);
            if (n.on() == null) continue;
            Body b = bodies.get(n.on());
            if (b == null) {
                problems.add("Node " + n.id() + " is on object " + n.on() + ", which does not exist");
                continue;
            }
            Set<String> f = faces(b, xyz(n.position()));
            if (f.isEmpty()) {
                problems.add("Node " + n.id() + " is not on the surface of " + b.id() + " (within " + TOLERANCE + ")");
            }
            faces.put(n.id(), f);
        }
        Curve[] curves = new Curve[doc.lines().size()];
        for (int i = 0; i < curves.length; i++) {
            Line l = doc.lines().get(i);
            Node a = nodes.get(l.from()), b = nodes.get(l.to());
            if (a == null || b == null || a.on() == null || !a.on().equals(b.on())) continue;
            Set<String> fa = faces.get(a.id()), fb = faces.get(b.id());
            if (fa == null || fb == null || fa.isEmpty() || fb.isEmpty()) continue;   // already reported
            Set<String> common = new HashSet<>(fa);
            common.retainAll(fb);
            Body body = bodies.get(a.on());
            String ends = "Line " + a.id() + "–" + b.id();
            if (common.isEmpty()) {
                problems.add(ends + " would cut through " + body.id() + ": its ends are on different faces, so add a point on the edge between them");
                continue;
            }
            double[] p = xyz(a.position()), q = xyz(b.position()), c = xyz(body.position());
            Curve curve = null;
            if (common.contains(SPHERE)) {
                curve = new Curve.Arc(c[0], c[1], c[2]);
            } else if (common.contains(SIDE)) {
                curve = new Curve.Helix(c[0], c[1], c[2], body.axis().ordinal());
            }
            if (curve != null && curve.turn(p, q) > Math.PI - 1e-6) {
                problems.add(ends + " joins opposite points of " + body.id()
                        + ", so the short way round is not defined: add a point between them");
                continue;
            }
            curves[i] = curve;
        }
        return curves;
    }

    /** The faces of the object a point is on (empty if it is not on the surface). */
    static Set<String> faces(Body b, double[] p) {
        double[] c = xyz(b.position());
        double[] d = {p[0] - c[0], p[1] - c[1], p[2] - c[2]};
        Set<String> out = new HashSet<>();
        switch (b.shape()) {
            case SPHERE -> {
                if (Math.abs(Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]) - b.radius()) <= TOLERANCE) out.add(SPHERE);
            }
            case CYLINDER -> {
                int a = b.axis().ordinal(), i = (a + 1) % 3, j = (a + 2) % 3;
                double h = d[a], rho = Math.hypot(d[i], d[j]), half = b.length() / 2;
                if (Math.abs(rho - b.radius()) <= TOLERANCE && Math.abs(h) <= half + TOLERANCE) out.add(SIDE);
                if (Math.abs(h - half) <= TOLERANCE && rho <= b.radius() + TOLERANCE) out.add("end+");
                if (Math.abs(h + half) <= TOLERANCE && rho <= b.radius() + TOLERANCE) out.add("end-");
            }
            case BOX -> {
                double[] half = {b.width() / 2, b.height() / 2, b.depth() / 2};
                for (int k = 0; k < 3; k++) {
                    if (Math.abs(d[k]) > half[k] + TOLERANCE) return out;
                }
                for (int k = 0; k < 3; k++) {
                    if (Math.abs(d[k] - half[k]) <= TOLERANCE) out.add("+" + "xyz".charAt(k));
                    if (Math.abs(d[k] + half[k]) <= TOLERANCE) out.add("-" + "xyz".charAt(k));
                }
            }
        }
        return out;
    }

    static double[] xyz(Position p) {
        return new double[] {p.x(), p.y(), p.z()};
    }
}
