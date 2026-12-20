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

    public static final List<Setting> SETTINGS = List.of(
            new Setting("wave.speed", 620.0,
                    "How fast the wave runs along a line: a line of length L between a still end and an open end"
                    + " sounds speed / L Hz on its own, and odd multiples of that"),
            new Setting("glyph.strength", 1.5,
                    "How strongly a glyph of size 1 draws the vibration toward its note"),
            new Setting("link.strength", 0.3,
                    "How strongly the hum links nearby lines across a gap"),
            new Setting("link.reach", 5.0,
                    "Distance beyond which the link is zero. Points closer than this along the same line are not"
                    + " linked either, since the line already joins them"),
            new Setting("link.fade", 2.0,
                    "The link fades as 1 / distance^fade (minus its value at the reach, so it reaches zero smoothly)"),
            new Setting("link.touch", 0.25,
                    "Lines closer than this, except where they meet at a node, count as touching, which is not allowed"),
            new Setting("sample.spacing", 0.125,
                    "Lines are sampled at this spacing to find the links across gaps"),
            new Setting("search.lowCents", -4850.0,
                    "Lowest pitch searched for vibrations, in cents from A4. The default is half a semitone below A0,"
                    + " the lowest note of a piano"),
            new Setting("search.highCents", 3950.0,
                    "Highest pitch searched for vibrations, in cents from A4. The default is half a semitone above C8,"
                    + " the highest note of a piano"),
            new Setting("search.steps", 4000.0,
                    "Steps in the first scan for vibrations, evenly spaced in pitch. Fewer is faster but can miss vibrations close together"),
            new Setting("drive.undriven", 1e-12,
                    "A vibration the battery drives less than this share of its best-driven vibration counts as"
                    + " undriven: it cannot power anything"),
            new Setting("hum.leak", 1e-3,
                    "How fast a vibration's hum leaks back to raw mana, against the best-driven vibration's drive."
                    + " A vibration settles where the battery's pumping equals the leak, so loudness is"
                    + " share x d / (d + leak), with d its drive over the best drive. 0 makes loudness share alone"),
            new Setting("tuner.wear", 1.5,
                    "Wear on a glyph wrapped in an octave tuner, against 1 for a plain glyph. Reported only: wear is"
                    + " not modelled yet"),
            new Setting("report.candidates", 5.0,
                    "How many candidate vibrations to list for each piece"),
            new Setting("eval.halfPointsCents", 10.0,
                    "Grading, not physics: an intended note this many cents off earns half points for accuracy."
                    + " Points are 1 / (1 + (cents off / this)^2), so the closer the more points"),
            new Setting("eval.loudnessTarget", 0.1,
                    "Grading, not physics: the loudness an intended note needs for full points, when the formula's"
                    + " intent sets no minLoudness"));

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
