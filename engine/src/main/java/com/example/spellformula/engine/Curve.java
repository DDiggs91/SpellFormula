package com.example.spellformula.engine;

/**
 * The shape of a line carved on a curved surface: it follows the surface the shortest way between its
 * two ends. A line with no curve (null) is straight. The wave on a line depends only on its length, so a
 * curve changes the sound through that length and through where the line lies (the hum).
 */
public sealed interface Curve permits Curve.Arc, Curve.Helix {

    /** The point a fraction t of the way from a to b along the curve. */
    double[] at(double[] a, double[] b, double t);

    /** The length from a to b along the curve. */
    double length(double[] a, double[] b);

    /** How far round the curve turns from a to b, in radians (used to choose how finely to sample it). */
    double turn(double[] a, double[] b);

    /** A great-circle arc on a sphere about this centre. */
    record Arc(double cx, double cy, double cz) implements Curve {

        @Override
        public double[] at(double[] a, double[] b, double t) {
            double[] c = {cx, cy, cz};
            double[] ua = unit(a, c), ub = unit(b, c);
            double ra = Geometry.distance(a, c), rb = Geometry.distance(b, c), r = ra + (rb - ra) * t;
            double w = angle(ua, ub);
            double wa, wb;
            if (w < 1e-12) {
                wa = 1 - t;
                wb = t;
            } else {
                wa = Math.sin((1 - t) * w) / Math.sin(w);
                wb = Math.sin(t * w) / Math.sin(w);
            }
            double[] p = new double[3];
            double[] dir = new double[3];
            for (int i = 0; i < 3; i++) dir[i] = wa * ua[i] + wb * ub[i];
            double norm = Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
            for (int i = 0; i < 3; i++) p[i] = c[i] + r * dir[i] / norm;
            return p;
        }

        @Override
        public double length(double[] a, double[] b) {
            double[] c = {cx, cy, cz};
            return turn(a, b) * (Geometry.distance(a, c) + Geometry.distance(b, c)) / 2;
        }

        @Override
        public double turn(double[] a, double[] b) {
            double[] c = {cx, cy, cz};
            return angle(unit(a, c), unit(b, c));
        }

        private static double[] unit(double[] p, double[] c) {
            double d = Geometry.distance(p, c);
            return new double[] {(p[0] - c[0]) / d, (p[1] - c[1]) / d, (p[2] - c[2]) / d};
        }

        private static double angle(double[] u, double[] v) {
            double dot = u[0] * v[0] + u[1] * v[1] + u[2] * v[2];
            return Math.acos(Math.clamp(dot, -1, 1));
        }
    }

    /**
     * A helix on the side of a cylinder whose axis runs along x (0), y (1) or z (2) through the centre: on
     * the unrolled side it is a straight line. It turns the short way round, and becomes a circle round the
     * staff or a straight line along it when the ends are level or in line.
     */
    record Helix(double cx, double cy, double cz, int axis) implements Curve {

        public Helix {
            if (axis < 0 || axis > 2) throw new IllegalArgumentException("axis is 0, 1 or 2");
        }

        @Override
        public double[] at(double[] a, double[] b, double t) {
            double[] ca = cylindrical(a), cb = cylindrical(b);
            double r = ca[0] + (cb[0] - ca[0]) * t;
            double theta = ca[1] + turnSigned(ca, cb) * t;
            double h = ca[2] + (cb[2] - ca[2]) * t;
            double[] c = {cx, cy, cz};
            int i = (axis + 1) % 3, j = (axis + 2) % 3;
            double[] p = new double[3];
            p[axis] = c[axis] + h;
            p[i] = c[i] + r * Math.cos(theta);
            p[j] = c[j] + r * Math.sin(theta);
            return p;
        }

        @Override
        public double length(double[] a, double[] b) {
            double[] ca = cylindrical(a), cb = cylindrical(b);
            double around = (ca[0] + cb[0]) / 2 * turnSigned(ca, cb);
            return Math.hypot(around, cb[2] - ca[2]);
        }

        @Override
        public double turn(double[] a, double[] b) {
            return Math.abs(turnSigned(cylindrical(a), cylindrical(b)));
        }

        /** {radius, angle, height along the axis} of a point. */
        double[] cylindrical(double[] p) {
            double[] c = {cx, cy, cz};
            int i = (axis + 1) % 3, j = (axis + 2) % 3;
            double u = p[i] - c[i], v = p[j] - c[j];
            return new double[] {Math.hypot(u, v), Math.atan2(v, u), p[axis] - c[axis]};
        }

        private static double turnSigned(double[] ca, double[] cb) {
            double d = cb[1] - ca[1];
            while (d > Math.PI) d -= 2 * Math.PI;
            while (d < -Math.PI) d += 2 * Math.PI;
            return d;
        }
    }

    /** Points along a line from a to b, straight (curve null) or curved, ends included, about 1° apart on a curve. */
    static double[][] polyline(Curve curve, double[] a, double[] b) {
        if (curve == null) return new double[][] {a, b};
        int n = Math.max(1, (int) Math.ceil(Math.toDegrees(curve.turn(a, b))));
        double[][] out = new double[n + 1][];
        for (int s = 0; s <= n; s++) out[s] = s == 0 ? a : s == n ? b : curve.at(a, b, (double) s / n);
        return out;
    }

    /** The shortest distance between two lines given as polylines (exact for straight lines). */
    static double distance(double[][] p, double[][] q) {
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i + 1 < p.length; i++) {
            for (int j = 0; j + 1 < q.length; j++) {
                best = Math.min(best, Geometry.segmentDistance(p[i], p[i + 1], q[j], q[j + 1]));
            }
        }
        return best;
    }

    /**
     * How close two polylines can come where the curves they stand for actually cross: each segment cuts
     * inside its curve by up to its sagitta, so curves that cross may show a small gap.
     */
    static double crossingSlack(Curve curve, double[] a, double[] b) {
        if (curve == null || curve.turn(a, b) < 1e-9) return 0;
        double radius = curve.length(a, b) / Math.max(curve.turn(a, b), 1e-12);
        return 2 * radius * (1 - Math.cos(Math.toRadians(0.5)));
    }
}
