package com.example.spellformula;

import com.example.spellformula.web.WorkbenchServer;
import java.io.IOException;
import java.nio.file.Path;

/** Starts the formula workbench. Run from the project folder: mvn compile exec:java */
public class App {

    static final int DEFAULT_PORT = 8080;

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        new WorkbenchServer(Path.of("config", "physics.properties"), Path.of("formulas")).start(port);
        System.out.println("Formula workbench running at http://localhost:" + port + "  (Ctrl+C to stop)");
    }
}
