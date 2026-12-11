package edu.najah.dbsim.db;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** The connection settings, read from db.properties. */
public record DbConfig(String url, String user, String password) {

    public static final Path DEFAULT_FILE = Path.of("db.properties");

    public static DbConfig load(Path file) {
        if (!Files.exists(file)) {
            throw new DatabaseException("The file db.properties is missing.\n"
                    + "Copy db.properties.example, name the copy db.properties, and write your password in it.");
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException e) {
            throw new DatabaseException("The file db.properties cannot be read.", e);
        }
        return new DbConfig(required(properties, "db.url"), required(properties, "db.user"),
                required(properties, "db.password"));
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key, "").trim();
        if (value.isEmpty()) {
            throw new DatabaseException("The setting " + key + " is missing in db.properties.");
        }
        return value;
    }

    /** Leaves the password out, so that it is never printed by accident. */
    @Override
    public String toString() {
        return "DbConfig[url=" + url + ", user=" + user + "]";
    }
}
