package com.husseinrubaie.portfolio_back.config;

import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Fails startup when the SQLite path is missing or unresolved.
 * Spring Boot leaves unresolvable placeholders as literal text when binding properties,
 * so without this check a missing SQLITE_DB_PATH silently creates a file named "${SQLITE_DB_PATH}".
 */
public class SqlitePathEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String PATH_PROPERTY = "app.sqlite.path";
    static final String CREATE_IF_MISSING_PROPERTY = "app.sqlite.create-if-missing";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String path;
        try {
            path = environment.getProperty(PATH_PROPERTY);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("'" + PATH_PROPERTY + "' could not be resolved: " + ex.getMessage(), ex);
        }
        if (path == null || path.isBlank() || path.contains("${")) {
            throw new IllegalStateException("'" + PATH_PROPERTY + "' is not set (got: " + path
                    + "). Set it for the active profile; for prod, set the SQLITE_DB_PATH environment variable.");
        }
        boolean createIfMissing = environment.getProperty(CREATE_IF_MISSING_PROPERTY, Boolean.class, false);
        if (!createIfMissing && !Files.exists(Path.of(path))) {
            throw new IllegalStateException("SQLite database not found at '" + path
                    + "'. Run scripts/setup.sh (or scripts/setup.ps1) on this environment first.");
        }
    }

    @Override
    public int getOrder() {
        // Run after application*.properties have been loaded
        return Ordered.LOWEST_PRECEDENCE;
    }
}
