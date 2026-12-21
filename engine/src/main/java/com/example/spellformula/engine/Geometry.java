package com.example.spellformula.engine;

/**
 * Distances in 3D. Points are {x, y, z}. Lines are straight segments in space: a formula lives in
 * free 3D, and a line that follows a curved surface is a chain of straight lines.
 */
public final class Geometry {

    private Geometry() {}

    /** The distance between two points. */
    public static double distance(double[] a, double[] b) {
        return Math.sqrt(square(b[0] - a[0]) + square(b[1] - a[1]) + square(b[2] - a[2]));
    }

    /** The point a fraction t of the way from a to b. */
    public static double[] lerp(double[] a, double[] b, double t) {
        return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    /**
     * The shortest distance between segments p1–q1 and p2–q2 (either may have no length). Follows the
     * closest-points method in Ericson, <i>Real-Time Collision Detection</i>, 5.1.9.
     */
    public static double segmentDistance(double[] p1, double[] q1, double[] p2, double[] q2) {
        double[] d1 = minus(q1, p1), d2 = minus(q2, p2), r = minus(p1, p2);
        double a = dot(d1, d1), e = dot(d2, d2), f = dot(d2, r);
        double s, t;
        if (a <= 1e-18 && e <= 1e-18) {
            return distance(p1, p2);
        }
        if (a <= 1e-18) {
            s = 0;
            t = Math.clamp(f / e, 0, 1);
        } else {
            double c = dot(d1, r);
            if (e <= 1e-18) {
                t = 0;
                s = Math.clamp(-c / a, 0, 1);
            } else {
                double b = dot(d1, d2), denom = a * e - b * b;
                s = denom > 0 ? Math.clamp((b * f - c * e) / denom, 0, 1) : 0;
                t = (b * s + f) / e;
                if (t < 0) {
                    t = 0;
                    s = Math.clamp(-c / a, 0, 1);
                } else if (t > 1) {
                    t = 1;
                    s = Math.clamp((b - c) / a, 0, 1);
                }
            }
        }
        return distance(lerp(p1, q1, s), lerp(p2, q2, t));
    }

    /** A point for messages: "(x, y)" on the flat sheet, "(x, y, z)" off it. */
    public static String format(double[] p) {
        return p[2] == 0 ? String.format("(%.2f, %.2f)", p[0], p[1]) : String.format("(%.2f, %.2f, %.2f)", p[0], p[1], p[2]);
    }

    private static double[] minus(double[] a, double[] b) {
        return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double square(double v) {
        return v * v;
    }
}
