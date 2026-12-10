package edu.najah.dbsim.db;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;

/** Database tests need a local db.properties file; without one they are skipped. */
public final class TestDatabase {

    private TestDatabase() {
    }

    public static DbConfig config() {
        assumeTrue(Files.exists(DbConfig.DEFAULT_FILE), "db.properties not found, database tests skipped");
        return DbConfig.load(DbConfig.DEFAULT_FILE);
    }

    public static Database open() {
        return new Database(config());
    }
}
