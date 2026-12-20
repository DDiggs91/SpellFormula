package com.example.spellformula.web;

import com.example.spellformula.engine.Formula;
import com.example.spellformula.engine.GlyphType;
import com.example.spellformula.engine.PatternNotation;
import com.example.spellformula.engine.Physics;
import com.example.spellformula.engine.Simulator;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Serves the formula workbench: the browser editor from src/main/resources/web, and a small JSON API.
 *
 * <ul>
 *   <li>GET /api/glyphs: the 12 glyphs
 *   <li>POST /api/simulate: formula in, report out
 *   <li>POST /api/pattern: {"pattern": "a---a-"} in, formula out (see PatternNotation)
 *   <li>GET, PUT /api/settings: the physics constants
 *   <li>GET /api/formulas: every saved formula with its report; PUT, DELETE /api/formulas/NAME
 * </ul>
 */
public final class WorkbenchServer {

    private static final Pattern SAFE_NAME = Pattern.compile("[\\p{L}\\p{N} _.()\\-]{1,80}");
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html", "js", "text/javascript", "css", "text/css");

    private final Gson gson = new GsonBuilder().serializeNulls().create();
    private final Path settingsFile;
    private final Path formulaDir;
    private Physics physics;

    public WorkbenchServer(Path settingsFile, Path formulaDir) throws IOException {
        this.settingsFile = settingsFile;
        this.formulaDir = Files.createDirectories(formulaDir);
        this.physics = Physics.load(settingsFile);
    }

    public HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.createContext("/api/glyphs", ex -> handle(ex, this::glyphs));
        server.createContext("/api/simulate", ex -> handle(ex, this::simulate));
        server.createContext("/api/pattern", ex -> handle(ex, this::pattern));
        server.createContext("/api/settings", ex -> handle(ex, this::settings));
        server.createContext("/api/formulas", ex -> handle(ex, this::formulas));
        server.createContext("/", this::serveStatic);
        server.start();
        return server;
    }

    private interface Handler {
        Object respond(HttpExchange exchange, String body) throws IOException;
    }

    /** Thrown to send a 4xx response with a message. */
    private static final class BadRequest extends RuntimeException {
        final int status;

        BadRequest(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private synchronized void handle(HttpExchange ex, Handler handler) throws IOException {
        try (ex) {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            int status = 200;
            Object result;
            try {
                result = handler.respond(ex, body);
            } catch (BadRequest e) {
                status = e.status;
                result = Map.of("error", e.getMessage());
            } catch (JsonParseException | IllegalArgumentException | NullPointerException e) {
                status = 400;
                result = Map.of("error", "Bad request: " + e.getMessage());
            } catch (RuntimeException | Error e) {
                e.printStackTrace();
                status = 500;
                result = Map.of("error", "Server error: " + e);
            }
            send(ex, status, "application/json", gson.toJson(result).getBytes(StandardCharsets.UTF_8));
        }
    }

    private Object glyphs(HttpExchange ex, String body) {
        return Arrays.stream(GlyphType.values())
                .map(t -> Map.of("id", t.name(), "symbol", t.symbol(), "name", t.displayName(), "note", t.note().label()))
                .toList();
    }

    private Object simulate(HttpExchange ex, String body) {
        requireMethod(ex, "POST");
        return Simulator.simulate(parseFormula(body), physics);
    }

    private Object pattern(HttpExchange ex, String body) {
        requireMethod(ex, "POST");
        JsonObject request = gson.fromJson(body, JsonObject.class);
        if (request == null || !request.has("pattern")) {
            throw new BadRequest(400, "Send {\"pattern\": \"...\"}");
        }
        return PatternNotation.parse(request.get("pattern").getAsString());
    }

    private Object settings(HttpExchange ex, String body) throws IOException {
        if (ex.getRequestMethod().equals("PUT")) {
            JsonObject changes = gson.fromJson(body, JsonObject.class);
            Physics updated = Physics.load(settingsFile);
            for (var change : changes.entrySet()) {
                updated.set(change.getKey(), change.getValue().getAsDouble());
            }
            updated.save(settingsFile);
            physics = updated;
        } else {
            requireMethod(ex, "GET");
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Physics.Setting s : Physics.SETTINGS) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", s.key());
            row.put("value", physics.get(s.key()));
            row.put("default", s.defaultValue());
            row.put("description", s.description());
            out.add(row);
        }
        return out;
    }

    private Object formulas(HttpExchange ex, String body) throws IOException {
        String path = ex.getRequestURI().getPath();
        String name = path.length() > "/api/formulas/".length()
                ? URLDecoder.decode(path.substring("/api/formulas/".length()), StandardCharsets.UTF_8)
                : null;
        switch (ex.getRequestMethod()) {
            case "GET" -> {
                List<Map<String, Object>> out = new ArrayList<>();
                try (Stream<Path> files = Files.list(formulaDir)) {
                    for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                        Formula formula = parseFormula(Files.readString(file));
                        String savedName = file.getFileName().toString().replaceFirst("\\.json$", "");
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("name", savedName);
                        row.put("formula", formula);
                        try {
                            row.put("report", Simulator.simulate(formula, physics));
                        } catch (IllegalArgumentException e) {
                            row.put("report", null);
                            row.put("error", e.getMessage());
                        }
                        out.add(row);
                    }
                }
                return out;
            }
            case "PUT" -> {
                Formula formula = parseFormula(body);
                Files.writeString(fileFor(name), new GsonBuilder().setPrettyPrinting().create().toJson(
                        formula.withName(name)));
                return Map.of("saved", name);
            }
            case "DELETE" -> {
                Files.deleteIfExists(fileFor(name));
                return Map.of("deleted", name);
            }
            default -> throw new BadRequest(405, "Method not allowed");
        }
    }

    private Path fileFor(String name) {
        if (name == null || !SAFE_NAME.matcher(name).matches() || name.startsWith(".")) {
            throw new BadRequest(400, "Names may use letters, digits, spaces and _ . ( ) -");
        }
        return formulaDir.resolve(name + ".json");
    }

    private Formula parseFormula(String json) {
        Formula formula = gson.fromJson(json, Formula.class);
        if (formula == null) {
            throw new BadRequest(400, "Send a formula");
        }
        if (formula.nodes().stream().anyMatch(n -> n == null || n.kind() == null)) {
            throw new BadRequest(400, "Every node needs a kind: glyph, joint or output");
        }
        if (formula.nodes().stream().anyMatch(n -> n.isGlyph() && n.type() == null)) {
            throw new BadRequest(400, "Unknown glyph type");
        }
        if (formula.lines().stream().anyMatch(l -> l == null)) {
            throw new BadRequest(400, "Empty line");
        }
        return formula;
    }

    private static void requireMethod(HttpExchange ex, String method) {
        if (!ex.getRequestMethod().equals(method)) {
            throw new BadRequest(405, "Use " + method);
        }
    }

    private void serveStatic(HttpExchange ex) throws IOException {
        try (ex) {
            String path = ex.getRequestURI().getPath();
            if (path.equals("/")) {
                path = "/index.html";
            }
            String extension = path.substring(path.lastIndexOf('.') + 1);
            InputStream in = path.contains("..") ? null : getClass().getResourceAsStream("/web" + path);
            if (in == null || !TYPES.containsKey(extension)) {
                send(ex, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
                return;
            }
            try (in) {
                send(ex, 200, TYPES.get(extension) + "; charset=utf-8", in.readAllBytes());
            }
        }
    }

    private static void send(HttpExchange ex, int status, String type, byte[] bytes) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }
}
