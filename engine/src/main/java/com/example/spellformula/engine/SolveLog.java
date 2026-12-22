package com.example.spellformula.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;

/**
 * What a simulation cost and which vibrations it found, for the solver benchmark. It only watches:
 * it changes nothing about the answer. A board with several circuits adds them all to one log.
 */
public final class SolveLog {

    /** The parts of a simulation, in order. */
    public enum Stage {
        /** Checks, sampling, links across gaps and merging. */
        SETUP,
        /** Counting vibrations at evenly spaced pitches. */
        SCAN,
        /** Homing in on each vibration the scan found. */
        REFINE,
        /** Each vibration's shape. */
        SHAPES,
        /** Choosing what each piece sounds, and the pushes. */
        CHOOSE
    }

    private final long[] nanos = new long[Stage.values().length];
    private final long[] solves = new long[Stage.values().length];
    private final LongAdder solved = new LongAdder();
    private final List<Double> modes = new ArrayList<>();
    private int size;

    private Stage stage;
    private long startedAt;
    private long solvedBefore;

    /** Ends the current stage and starts the next. */
    void start(Stage next) {
        stop();
        stage = next;
        solvedBefore = solved.sum();
        startedAt = System.nanoTime();
    }

    void stop() {
        if (stage == null) return;
        nanos[stage.ordinal()] += System.nanoTime() - startedAt;
        solves[stage.ordinal()] += solved.sum() - solvedBefore;
        stage = null;
    }

    /** Counts one factoring of the whole system. Safe to call from several threads. */
    void solved() {
        solved.increment();
    }

    void circuit(int rows) {
        size = Math.max(size, rows);
    }

    void mode(double hz, int shapesSharingIt) {
        for (int i = 0; i < shapesSharingIt; i++) {
            modes.add(hz);
        }
    }

    public double seconds(Stage s) {
        return nanos[s.ordinal()] / 1e9;
    }

    /** How many times the whole system was factored in a stage. */
    public long solves(Stage s) {
        return solves[s.ordinal()];
    }

    public long totalSolves() {
        return Arrays.stream(solves).sum();
    }

    /** Every vibration found, in Hz, low to high within each circuit; one that several shapes share is repeated. */
    public List<Double> modes() {
        return List.copyOf(modes);
    }

    /** Rows in the largest circuit's system of equations. */
    public int size() {
        return size;
    }
}
