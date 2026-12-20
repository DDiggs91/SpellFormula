package com.example.spellformula.web;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the workbench keeps its files, relative to the working directory.
 *
 * @param settingsFile the physics constants (spellformula.settings-file)
 * @param formulaDir the saved formulas, one JSON file each (spellformula.formula-dir)
 */
@ConfigurationProperties("spellformula")
public record WorkbenchProperties(
        @DefaultValue("config/physics.properties") Path settingsFile,
        @DefaultValue("formulas") Path formulaDir) {}
