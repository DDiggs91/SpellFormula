package com.example.spellformula.benchmark;

import com.example.spellformula.engine.Report;
import com.example.spellformula.engine.Report.Candidate;
import com.example.spellformula.engine.Report.GlyphResult;
import com.example.spellformula.engine.Report.LineResult;
import com.example.spellformula.engine.Report.PieceResult;
import com.example.spellformula.engine.SolveLog;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * The answer a formula should get: every vibration in range, and the whole report. Saved from the
 * original solver, so a faster one can be held to it.
 */
record Reference(List<Double> modes, Report report) {

    /** How far a new answer may be from the reference. Far below anything that can be heard or seen. */
    static final double PITCH_CENTS = 1e-3;
    static final double LEVEL = 1e-5;
    static final double PUSH_CENTS = 1e-2;
    static final double WAVE = 3e-4;

    static final Path FOLDER = Path.of("src/test/resources/benchmark");
    static final JsonMapper JSON = JsonMapper.builder().build();

    static Reference of(SolveLog log, Report report) {
        return new Reference(log.modes(), report);
    }

    static Path file(Path folder, String name) {
        return folder.resolve("reference").resolve(name + ".json");
    }

    static Reference load(Path folder, String name) throws IOException {
        return JSON.readValue(Files.readString(file(folder, name)), Reference.class);
    }

    /**
     * The largest differences from another answer, and what is out of bounds.
     *
     * @param pitchCents over all vibrations and every piece's candidates
     * @param level over strengths, shares, holds, drives, loudnesses and glyph influences
     */
    record Difference(double pitchCents, double level, double pushCents, double wave, List<String> problems) {
        boolean same() {
            return problems.isEmpty();
        }
    }

    /** Collects the largest difference of one sort, and says where it went out of bounds. */
    private static final class Worst {
        final String what;
        final double limit;
        final List<String> problems;
        double most;
        int over;

        Worst(String what, double limit, List<String> problems) {
            this.what = what;
            this.limit = limit;
            this.problems = problems;
        }

        void add(String where, Double expected, Double actual) {
            if (expected == null && actual == null) return;
            if (expected == null || actual == null) {
                problems.add(where + ": expected " + expected + " but got " + actual);
                return;
            }
            double d = Math.abs(expected - actual);
            if (!(d <= limit) && over++ < 3) {
                problems.add(where + ": " + what + " expected " + expected + " but got " + actual);
            }
            most = Math.max(most, Double.isNaN(d) ? Double.POSITIVE_INFINITY : d);
        }
    }

    Difference compare(Reference other) {
        List<String> problems = new ArrayList<>();
        Worst pitch = new Worst("cents", PITCH_CENTS, problems);
        Worst level = new Worst("level", LEVEL, problems);
        Worst push = new Worst("push", PUSH_CENTS, problems);
        Worst wave = new Worst("wave", WAVE, problems);
        if (sameSize("vibrations", modes, other.modes, problems)) {
            for (int i = 0; i < modes.size(); i++) {
                pitch.add("vibration " + i, cents(modes.get(i)), cents(other.modes.get(i)));
            }
        }
        if (sameSize("pieces", report.pieces(), other.report.pieces(), problems)) {
            for (int i = 0; i < report.pieces().size(); i++) {
                PieceResult a = report.pieces().get(i), b = other.report.pieces().get(i);
                String where = "piece " + a.index();
                if (a.silent() != b.silent() || a.battery() != b.battery() || !a.source().equals(b.source())) {
                    problems.add(where + ": not the same piece, or silent in only one");
                }
                if (!sameSize(where + " candidates", a.candidates(), b.candidates(), problems)) continue;
                for (int c = 0; c < a.candidates().size(); c++) {
                    Candidate x = a.candidates().get(c), y = b.candidates().get(c);
                    String at = where + " candidate " + (c + 1);
                    pitch.add(at, x.cents(), y.cents());
                    level.add(at + " strength", x.strength(), y.strength());
                    level.add(at + " share", x.share(), y.share());
                    level.add(at + " hold", x.hold(), y.hold());
                    level.add(at + " drive", x.drive(), y.drive());
                    level.add(at + " loudness", x.loudness(), y.loudness());
                }
            }
        }
        if (sameSize("glyphs", report.glyphs(), other.report.glyphs(), problems)) {
            for (int i = 0; i < report.glyphs().size(); i++) {
                GlyphResult a = report.glyphs().get(i), b = other.report.glyphs().get(i);
                level.add("glyph " + a.node() + " influence", a.influence(), b.influence());
                push.add("glyph " + a.node(), a.pushCents(), b.pushCents());
            }
        }
        if (sameSize("lines", report.lines(), other.report.lines(), problems)) {
            for (int i = 0; i < report.lines().size(); i++) {
                LineResult a = report.lines().get(i), b = other.report.lines().get(i);
                String where = "line " + a.from() + "–" + a.to();
                push.add(where, a.pushCents(), b.pushCents());
                if (!sameSize(where + " wave", a.wave(), b.wave(), problems)) continue;
                for (int q = 0; q < a.wave().size(); q++) {
                    wave.add(where, a.wave().get(q), b.wave().get(q));
                }
            }
        }
        return new Difference(pitch.most, level.most, push.most, wave.most, problems);
    }

    private static boolean sameSize(String what, List<?> a, List<?> b, List<String> problems) {
        if (a.size() == b.size()) return true;
        problems.add(what + ": expected " + a.size() + " but got " + b.size());
        return false;
    }

    private static double cents(double hz) {
        return 1200 * Math.log(hz / 440) / Math.log(2);
    }
}
