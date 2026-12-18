package com.cover.mapper;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

public final class DatabaseConnection {
    private DatabaseConnection() {}

    public static Connection open() throws IOException, SQLException {
        try (var input = DatabaseConnection.class.getResourceAsStream("/application.yml")) {
            if (input == null) {
                throw new IOException("Missing src/main/resources/application.yml");
            }
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            Object config = new Yaml(new SafeConstructor(options)).load(input);
            if (!(config instanceof Map<?, ?> settings) || !(settings.get("mysql") instanceof Map<?, ?> mysql)) {
                throw new IOException("application.yml must contain a mysql section");
            }
            return DriverManager.getConnection(mysqlSetting(mysql, "url"),
                    mysqlSetting(mysql, "username"), mysqlSetting(mysql, "password"));
        }
    }

    private static String mysqlSetting(Map<?, ?> mysql, String key) throws IOException {
        if (mysql.get(key) instanceof String value && !value.isBlank()) {
            return value;
        }
        throw new IOException("application.yml: mysql." + key + " must be a non-empty string");
    }
}
