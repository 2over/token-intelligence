package com.cover.config;

import java.io.IOException;
import java.util.Map;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

public final class ApplicationConfig {
    private ApplicationConfig() {}

    public static Map<?, ?> section(String name) throws IOException {
        try (var input = ApplicationConfig.class.getResourceAsStream("/application.yml")) {
            if (input == null) throw new IOException("Missing src/main/resources/application.yml");
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            Object config = new Yaml(new SafeConstructor(options)).load(input);
            if (!(config instanceof Map<?, ?> settings) || !(settings.get(name) instanceof Map<?, ?> section)) {
                throw new IOException("application.yml must contain a " + name + " section");
            }
            return section;
        }
    }

    public static String requiredString(Map<?, ?> section, String name, String key) throws IOException {
        if (section.get(key) instanceof String value && !value.isBlank()) return value;
        throw new IOException("application.yml: " + name + "." + key + " must be a non-empty string");
    }
}
