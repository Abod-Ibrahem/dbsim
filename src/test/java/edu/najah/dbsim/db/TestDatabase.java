package edu.najah.dbsim.db;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;

public final class TestDatabase {

    private TestDatabase() {
    }

    public static DbConfig config() {
        String testConfig = System.getProperty("dbsim.test.config");
        if (testConfig != null) {
            return DbConfig.load(Path.of(testConfig));
        }
        assumeTrue(Files.exists(DbConfig.DEFAULT_FILE), "db.properties not found, database tests skipped");
        return DbConfig.load(DbConfig.DEFAULT_FILE);
    }

    public static Database open() {
        return new Database(config());
    }
}
