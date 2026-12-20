package com.example.spellformula;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Starts the formula workbench on http://localhost:8080 (change it with --server.port=N).
 * Run from the repo root, where config/ and formulas/ are: mvn compile spring-boot:run
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class App {

    public static void main(String[] args) {
        SpringApplication.run(App.class, args);
    }
}
