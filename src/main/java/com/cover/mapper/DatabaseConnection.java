package com.cover.mapper;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import com.cover.config.ApplicationConfig;

public final class DatabaseConnection {
    private DatabaseConnection() {}

    public static Connection open() throws IOException, SQLException {
        var mysql = ApplicationConfig.section("mysql");
        return DriverManager.getConnection(ApplicationConfig.requiredString(mysql, "mysql", "url"),
                ApplicationConfig.requiredString(mysql, "mysql", "username"),
                ApplicationConfig.requiredString(mysql, "mysql", "password"));
    }
}
