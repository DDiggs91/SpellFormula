package com.example.spellformula.engine;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Every tunable number in the provisional physics. See docs/provisional-physics.md for the rules
 * these feed into. Values are saved in config/physics.properties.
 */
public final class Physics {

    /** One tunable constant. */
    public record Setting(String key, double defaultValue, String description) {}

    private static final String[] INTERVALS = {
        "unison/octave", "minor 2nd", "major 2nd", "minor 3rd", "major 3rd", "perfect 4th",
        "tritone", "perfect 5th", "minor 6th", "major 6th", "minor 7th", "major 7th"};
    private static final double[] DISSONANCE = {0.0, 1.0, 0.8, 0.35, 0.3, 0.15, 0.9, 0.1, 0.4, 0.35, 0.7, 0.95};

    public static final List<Setting> SETTINGS = buildSettings();

    private static List<Setting> buildSettings() {
        var list = new java.util.ArrayList<>(List.of(
                new Setting("glyph.drawPerSize", 1.0, "Mana per second a glyph of size 1 draws to do its work"),
                new Setting("glyph.integrityPerSize", 36000.0, "Wear a glyph of size 1 can take before it is fully worn"),
                new Setting("glyph.pull", 1.0, "How strongly a glyph pulls its local hum toward its note (scales loudness × mana reaching it)"),
                new Setting("reinforce.strength", 0.5, "Extra loudness from each nearby glyph of the same note, at zero distance"),
                new Setting("line.lossLength", 20.0, "Line length over which about 63% of the mana entering a line leaks to raw"),
                new Setting("line.stiffness", 0.2, "How strongly a line pulls the hums at its two ends together"),
                new Setting("line.reach", 5.0, "Line length over which a line's pull falls to about 37%"),
                new Setting("neighbour.reach", 3.0, "Distance within which unconnected glyphs pull each other's hums"),
                new Setting("neighbour.stiffness", 0.05, "How strongly unconnected neighbours pull each other's hums, at zero distance"),
                new Setting("wear.perMana", 1.0, "Wear a glyph takes for each unit of mana passing through it"),
                new Setting("wear.forcing", 4.0, "Extra wear from dissonance: wear × (1 + this × dissonance)"),
                new Setting("search.stepCents", 1.0, "Step size, in cents, when searching for the least-tension state")));
        for (int i = 0; i < 12; i++) {
            list.add(new Setting("dissonance." + i, DISSONANCE[i],
                    "Dissonance of " + i + " semitones (" + INTERVALS[i] + "), from 0 (consonant) to 1"));
        }
        return List.copyOf(list);
    }

    private final Map<String, Double> values = new LinkedHashMap<>();

    public Physics() {
        SETTINGS.forEach(s -> values.put(s.key(), s.defaultValue()));
    }

    public double get(String key) {
        Double value = values.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Unknown setting: " + key);
        }
        return value;
    }

    public Physics set(String key, double value) {
        get(key);
        values.put(key, value);
        return this;
    }

    public Map<String, Double> values() {
        return Map.copyOf(values);
    }

    /** Dissonance of an interval in semitones, interpolating between whole semitones. */
    public double dissonance(double semitones) {
        double s = ((semitones % 12) + 12) % 12;
        int low = (int) Math.floor(s);
        double fraction = s - low;
        double a = get("dissonance." + (low % 12));
        double b = get("dissonance." + ((low + 1) % 12));
        return a + (b - a) * fraction;
    }

    /** Loads values from a properties file, ignoring unknown keys; writes the defaults if it is missing. */
    public static Physics load(Path file) throws IOException {
        Physics physics = new Physics();
        if (!Files.exists(file)) {
            physics.save(file);
            return physics;
        }
        Properties props = new Properties();
        try (Reader in = Files.newBufferedReader(file)) {
            props.load(in);
        }
        for (Setting s : SETTINGS) {
            String raw = props.getProperty(s.key());
            if (raw != null) {
                physics.set(s.key(), Double.parseDouble(raw.trim()));
            }
        }
        return physics;
    }

    public void save(Path file) throws IOException {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        StringBuilder out = new StringBuilder(
                "# Provisional physics constants. Edit here or in the workbench's Settings tab.\n"
                + "# The rules that use them are described in docs/provisional-physics.md.\n");
        for (Setting s : SETTINGS) {
            out.append("\n# ").append(s.description()).append(" (default ").append(s.defaultValue()).append(")\n")
                    .append(s.key()).append('=').append(get(s.key())).append('\n');
        }
        try (Writer w = Files.newBufferedWriter(file)) {
            w.write(out.toString());
        }
    }
}
