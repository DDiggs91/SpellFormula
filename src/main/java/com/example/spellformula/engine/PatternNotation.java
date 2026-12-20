package com.example.spellformula.engine;

import com.example.spellformula.engine.Formula.Line;
import com.example.spellformula.engine.Formula.Node;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds a formula from the short pattern notation used in experiments/sheet.py.
 *
 * <ul>
 *   <li>A note letter (a to g, with # for sharp, such as c#) is a glyph of that note: lower case
 *       size 1, upper case size 2.
 *   <li>Each - is one unit of line.
 *   <li>Y(p, q) splits into 2 branches, at -30 and +30 degrees; X(p, q, r) into 3, at -45, 0 and +45.
 *   <li>A path ending in dashes runs on to an output; one ending on a glyph is a dead end.
 *   <li>The first pattern is the battery's: it starts at (0, 0) heading along +x, with 1 unit of line
 *       before the first glyph unless it starts with -.
 *   <li>More patterns follow after ;, each placed as {@code pattern @ x, y} or
 *       {@code pattern @ x, y, angle}: a separate path starting at (x, y), with no lead and no battery.
 * </ul>
 *
 * Example: {@code ---a---a-; a---a @ 3, 1}.
 */
public final class PatternNotation {

    private static final double LARGE = 2.0;

    private PatternNotation() {}

    /** One straight run of a pattern: its length, the glyphs on it, and how it ends. */
    private static final class Run {
        double length;
        final List<GlyphType> glyphs = new ArrayList<>();
        final List<Double> sizes = new ArrayList<>();
        final List<Double> offsets = new ArrayList<>();
        char split;               // 'Y', 'X' or 0
        List<Run> branches = List.of();
        boolean output;
    }

    public static Formula parse(String text) {
        String[] parts = text.split(";");
        Builder b = new Builder();
        String main = parts[0].replaceAll("\\s", "");
        double lead = main.isEmpty() || main.charAt(0) == '-' ? 0.0 : 1.0;
        b.lay(parseRun(main, lead), Formula.BATTERY, 0, 0, 0.0);
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i].trim();
            if (part.isEmpty()) {
                continue;
            }
            int at = part.indexOf('@');
            if (at < 0) {
                throw new IllegalArgumentException("A separate path needs a place: pattern @ x, y");
            }
            String pattern = part.substring(0, at).replaceAll("\\s", "");
            String[] where = part.substring(at + 1).split(",");
            if (where.length < 2 || where.length > 3) {
                throw new IllegalArgumentException("Place a separate path as @ x, y or @ x, y, angle");
            }
            double x = Double.parseDouble(where[0].trim());
            double y = Double.parseDouble(where[1].trim());
            double angle = where.length == 3 ? Double.parseDouble(where[2].trim()) : 0.0;
            Run run = parseRun(pattern, 0.0);
            int start;
            if (!run.offsets.isEmpty() && run.offsets.getFirst() == 0.0) {
                start = b.node(Node.glyph(run.glyphs.getFirst(), run.sizes.getFirst(), x, y));
                b.skipFirstGlyph = true;
            } else {
                start = b.node(Node.joint(x, y));
            }
            b.lay(run, start, x, y, angle);
        }
        return new Formula(null, new Formula.Battery(0, 0), b.nodes, b.lines);
    }

    private static Run parseRun(String text, double lead) {
        int[] pos = {0};
        Run run = parseRun(text, pos, lead);
        if (pos[0] != text.length()) {
            throw new IllegalArgumentException("Unexpected '" + text.charAt(pos[0]) + "' in " + text);
        }
        return run;
    }

    private static Run parseRun(String text, int[] pos, double lead) {
        Run run = new Run();
        run.length = lead;
        boolean lastWasLine = lead > 0;
        while (pos[0] < text.length() && text.charAt(pos[0]) != ',' && text.charAt(pos[0]) != ')') {
            char ch = text.charAt(pos[0]);
            if (ch == '-') {
                run.length += 1;
                lastWasLine = true;
                pos[0]++;
            } else if (ch == 'Y' || ch == 'X') {
                if (pos[0] + 1 >= text.length() || text.charAt(pos[0] + 1) != '(') {
                    throw new IllegalArgumentException(ch + " must be followed by ( in " + text);
                }
                pos[0] += 2;
                List<Run> branches = new ArrayList<>();
                while (true) {
                    branches.add(parseRun(text, pos, 0.0));
                    if (pos[0] >= text.length()) {
                        throw new IllegalArgumentException("Missing ) in " + text);
                    }
                    char close = text.charAt(pos[0]++);
                    if (close == ')') {
                        break;
                    }
                }
                int want = ch == 'Y' ? 2 : 3;
                if (branches.size() != want) {
                    throw new IllegalArgumentException(ch + " needs " + want + " branches in " + text);
                }
                run.split = ch;
                run.branches = branches;
                return run;
            } else if ("abcdefgABCDEFG".indexOf(ch) >= 0) {
                boolean sharp = pos[0] + 1 < text.length() && text.charAt(pos[0] + 1) == '#';
                String name = Character.toUpperCase(ch) + (sharp ? "_SHARP" : "");
                Note note;
                try {
                    note = Note.valueOf(name);
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("There is no note " + ch + "# in " + text);
                }
                if (!run.offsets.isEmpty() && run.offsets.getLast() == run.length) {
                    throw new IllegalArgumentException("Glyphs need line between them in " + text);
                }
                run.glyphs.add(glyphFor(note));
                run.sizes.add(Character.isUpperCase(ch) ? LARGE : 1.0);
                run.offsets.add(run.length);
                lastWasLine = false;
                pos[0] += sharp ? 2 : 1;
            } else {
                throw new IllegalArgumentException("Unknown symbol '" + ch + "' in " + text);
            }
        }
        run.output = lastWasLine;
        return run;
    }

    private static GlyphType glyphFor(Note note) {
        for (GlyphType t : GlyphType.values()) {
            if (t.note() == note) {
                return t;
            }
        }
        throw new IllegalStateException("No glyph for " + note);
    }

    private static final class Builder {
        final List<Node> nodes = new ArrayList<>();
        final List<Line> lines = new ArrayList<>();
        boolean skipFirstGlyph;

        int node(Node n) {
            nodes.add(n);
            return nodes.size() - 1;
        }

        void lay(Run run, int start, double x, double y, double angle) {
            double dx = Math.cos(Math.toRadians(angle)), dy = Math.sin(Math.toRadians(angle));
            int prev = start;
            double prevOffset = 0;
            for (int g = 0; g < run.glyphs.size(); g++) {
                double off = run.offsets.get(g);
                if (off == 0) {
                    if (skipFirstGlyph) {
                        skipFirstGlyph = false;
                        continue;
                    }
                    if (start == Formula.BATTERY || nodes.get(start).isGlyph()) {
                        throw new IllegalArgumentException("A glyph needs line before it here");
                    }
                    Node j = nodes.get(start);
                    nodes.set(start, Node.glyph(run.glyphs.get(g), run.sizes.get(g), j.x(), j.y()));
                    continue;
                }
                int n = node(Node.glyph(run.glyphs.get(g), run.sizes.get(g), x + dx * off, y + dy * off));
                lines.add(new Line(prev, n));
                prev = n;
                prevOffset = off;
            }
            skipFirstGlyph = false;
            double ex = x + dx * run.length, ey = y + dy * run.length;
            if (run.split != 0) {
                int junction = prev;
                if (run.length > prevOffset || prev == start && run.length > 0) {
                    junction = node(Node.joint(ex, ey));
                    lines.add(new Line(prev, junction));
                }
                double[] turns = run.split == 'Y' ? new double[] {-30, 30} : new double[] {-45, 0, 45};
                for (int b = 0; b < run.branches.size(); b++) {
                    lay(run.branches.get(b), junction, ex, ey, angle + turns[b]);
                }
            } else if (run.output) {
                int out = node(Node.output(ex, ey));
                lines.add(new Line(prev, out));
            } else if (run.glyphs.isEmpty() && run.length == 0) {
                throw new IllegalArgumentException("A branch is empty");
            }
        }
    }
}
