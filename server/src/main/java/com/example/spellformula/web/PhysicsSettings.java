package com.example.spellformula.web;

import com.example.spellformula.engine.Physics;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** The physics constants in use, loaded from and saved to the settings file. */
@Service
public class PhysicsSettings {

    /** One constant as the UI shows it. */
    public record Row(String key, double value, double defaultValue, String description) {}

    private final WorkbenchProperties properties;
    private volatile Physics physics;

    public PhysicsSettings(WorkbenchProperties properties) throws IOException {
        this.properties = properties;
        this.physics = Physics.load(properties.settingsFile());
    }

    /** The constants in use. Never changed once returned; an update swaps in a new one. */
    public Physics physics() {
        return physics;
    }

    public List<Row> rows() {
        Physics p = physics;
        return Physics.SETTINGS.stream()
                .map(s -> new Row(s.key(), p.get(s.key()), s.defaultValue(), s.description()))
                .toList();
    }

    /** Applies the changes, saves them, and puts them in use. */
    public synchronized List<Row> update(Map<String, Double> changes) {
        try {
            Physics updated = Physics.load(properties.settingsFile());
            for (var change : changes.entrySet()) {
                if (change.getValue() == null) {
                    throw new IllegalArgumentException("No value for " + change.getKey());
                }
                updated.set(change.getKey(), change.getValue());
            }
            updated.save(properties.settingsFile());
            physics = updated;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return rows();
    }
}
