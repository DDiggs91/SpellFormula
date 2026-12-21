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
 * way. Lines between points not on one object are straight. No line may go through an object, and no
 * point may be inside one it is not on.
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
        for (Node n : doc.nodes()) {
            double[] p = xyz(n.position());
            for (Body b : bodies.values()) {
                if (!b.id().equals(n.on()) && cuts(b, p, p)) problems.add("Node " + n.id() + " is inside " + b.id());
            }
        }
        Curve[] curves = new Curve[doc.lines().size()];
        for (int i = 0; i < curves.length; i++) {
            Line l = doc.lines().get(i);
            Node a = nodes.get(l.from()), b = nodes.get(l.to());
            if (a == null || b == null) continue;
            if (a.on() == null || !a.on().equals(b.on())) {
                passesThrough(l, xyz(a.position()), xyz(b.position()), null, null, bodies.values(), problems);
                continue;
            }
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
            passesThrough(l, p, q, curve, curve == null ? null : body, bodies.values(), problems);
        }
        return curves;
    }

    /**
     * Reports a line that goes inside an object: lines run on surfaces or through the air, never through
     * stone. A curved line is checked in short pieces against the other objects (it lies on its own).
     */
    private static void passesThrough(Line l, double[] p, double[] q, Curve curve, Body own, Iterable<Body> bodies,
            List<String> problems) {
        int steps = curve == null ? 1 : Math.max(1, (int) Math.ceil(curve.length(p, q) / 0.05));
        for (Body b : bodies) {
            if (b == own) continue;
            double[] from = p;
            for (int k = 1; k <= steps; k++) {
                double[] to = curve == null ? q : curve.at(p, q, (double) k / steps);
                if (cuts(b, from, to)) {
                    problems.add("Line " + l.from() + "–" + l.to() + " passes through " + b.id()
                            + ": lines may run on an object's surface but not through it, so go round it");
                    return;
                }
                from = to;
            }
        }
    }

    /**
     * Whether the segment p–q goes inside b, deeper than {@link #TOLERANCE} under its surface (p = q
     * asks whether the point is inside).
     */
    static boolean cuts(Body b, double[] p, double[] q) {
        double[] c = xyz(b.position());
        double[] d = {q[0] - p[0], q[1] - p[1], q[2] - p[2]}, s = {p[0] - c[0], p[1] - c[1], p[2] - c[2]};
        double[] t = {0, 1};
        boolean inside = switch (b.shape()) {
            case SPHERE -> disc(new int[] {0, 1, 2}, b.radius(), d, s, t);
            case BOX -> slab(0, b.width() / 2, d, s, t) && slab(1, b.height() / 2, d, s, t) && slab(2, b.depth() / 2, d, s, t);
            case CYLINDER -> {
                int a = b.axis().ordinal();
                yield slab(a, b.length() / 2, d, s, t) && disc(new int[] {(a + 1) % 3, (a + 2) % 3}, b.radius(), d, s, t);
            }
        };
        return inside;
    }

    /** Narrows t to where the segment is strictly between the planes ±half (less the tolerance) on axis k. */
    private static boolean slab(int k, double half, double[] d, double[] s, double[] t) {
        double h = half - TOLERANCE;
        if (h <= 0) return false;
        if (Math.abs(d[k]) < 1e-12) return Math.abs(s[k]) < h;
        double lo = (-h - s[k]) / d[k], hi = (h - s[k]) / d[k];
        t[0] = Math.max(t[0], Math.min(lo, hi));
        t[1] = Math.min(t[1], Math.max(lo, hi));
        return t[0] < t[1];
    }

    /** Narrows t to where the segment is strictly within radius (less the tolerance), measured over the axes ks. */
    private static boolean disc(int[] ks, double radius, double[] d, double[] s, double[] t) {
        double r = radius - TOLERANCE, aa = 0, bb = 0, cc = -r * r;
        for (int k : ks) {
            aa += d[k] * d[k];
            bb += 2 * d[k] * s[k];
            cc += s[k] * s[k];
        }
        if (aa < 1e-24) return cc < 0;
        double disc = bb * bb - 4 * aa * cc;
        if (disc <= 0) return false;
        double e = Math.sqrt(disc);
        t[0] = Math.max(t[0], (-bb - e) / (2 * aa));
        t[1] = Math.min(t[1], (-bb + e) / (2 * aa));
        return t[0] < t[1];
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
