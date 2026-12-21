package com.example.spellformula.web;

import com.example.spellformula.engine.GlyphType;
import com.example.spellformula.engine.Physics;
import com.example.spellformula.engine.Report;
import com.example.spellformula.format.BoardSimulator;
import com.example.spellformula.format.Evaluator;
import com.example.spellformula.format.FormulaDocument;
import com.example.spellformula.format.FormulaFormat;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The workbench's JSON API. Formulas travel in the format of schema/formula.schema.json, served at
 * /schema/formula.schema.json.
 *
 * <ul>
 *   <li>GET /api/glyphs: the 12 glyphs
 *   <li>POST /api/simulate: formula in, report out (with the grades, when the formula has an intent)
 *   <li>GET, PUT /api/settings: the physics constants
 *   <li>GET /api/formulas: every saved formula with its report; PUT, DELETE /api/formulas/NAME
 * </ul>
 */
@RestController
public class ApiController {

    /** One glyph as the UI lists it. */
    public record Glyph(String id, String symbol, String name, String note) {}

    /** A saved formula and its report, or why there is none. */
    public record Saved(String name, FormulaDocument formula, Simulation report, String error) {}

    /**
     * A simulation: the report's fields, plus the grades when the formula has an intent (otherwise
     * evaluation is null).
     */
    public record Simulation(@JsonUnwrapped Report report, Evaluator.Evaluation evaluation) {}

    private final PhysicsSettings settings;
    private final FormulaStore store;

    public ApiController(PhysicsSettings settings, FormulaStore store) {
        this.settings = settings;
        this.store = store;
    }

    @GetMapping(path = "/schema/formula.schema.json", produces = "application/schema+json")
    public String schema() {
        return FormulaFormat.schemaText();
    }

    @GetMapping("/api/glyphs")
    public List<Glyph> glyphs() {
        return Arrays.stream(GlyphType.values())
                .map(t -> new Glyph(t.name(), t.symbol(), t.displayName(), t.note().label()))
                .toList();
    }

    @PostMapping(path = "/api/simulate", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Simulation simulate(@RequestBody String body) {
        return simulate(FormulaFormat.read(body));
    }

    @GetMapping("/api/settings")
    public List<PhysicsSettings.Row> getSettings() {
        return settings.rows();
    }

    @PutMapping("/api/settings")
    public List<PhysicsSettings.Row> putSettings(@RequestBody Map<String, Double> changes) {
        return settings.update(changes);
    }

    @GetMapping("/api/formulas")
    public List<Saved> formulas() throws IOException {
        return store.list().stream().map(entry -> {
            if (entry.formula() == null) {
                return new Saved(entry.name(), null, null, entry.error());
            }
            try {
                return new Saved(entry.name(), entry.formula(), simulate(entry.formula()), null);
            } catch (RuntimeException e) {
                return new Saved(entry.name(), entry.formula(), null, e.getMessage());
            }
        }).toList();
    }

    @PutMapping(path = "/api/formulas/{name}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, String> save(@PathVariable String name, @RequestBody String body) throws IOException {
        FormulaDocument doc = FormulaFormat.read(body);
        FormulaFormat.checkBoard(doc); // refuse what the simulator cannot run yet (z != 0, ...)
        store.save(name, doc);
        return Map.of("saved", name);
    }

    @DeleteMapping("/api/formulas/{name}")
    public Map<String, String> delete(@PathVariable String name) throws IOException {
        store.delete(name);
        return Map.of("deleted", name);
    }

    private Simulation simulate(FormulaDocument doc) {
        Physics physics = settings.physics();
        Report report = BoardSimulator.simulate(doc, physics);
        return new Simulation(report, Evaluator.evaluate(doc, report, physics));
    }
}
