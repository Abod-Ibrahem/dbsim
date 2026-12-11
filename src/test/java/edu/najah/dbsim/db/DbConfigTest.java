package edu.najah.dbsim.db;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DbConfigTest {

    @TempDir
    Path folder;

    @Test
    void readsAddressUserAndPassword() throws Exception {
        Path file = folder.resolve("db.properties");
        Files.writeString(file, "db.url=jdbc:postgresql://localhost:5432/x\ndb.user=dbsim_app\ndb.password=secret\n");

        DbConfig config = DbConfig.load(file);

        assertEquals("jdbc:postgresql://localhost:5432/x", config.url());
        assertEquals("dbsim_app", config.user());
        assertEquals("secret", config.password());
    }

    @Test
    void missingFileTellsTheUserToCopyTheExample() {
        DatabaseException e = assertThrows(DatabaseException.class,
                () -> DbConfig.load(folder.resolve("db.properties")));
        assertTrue(e.getMessage().contains("db.properties.example"), e.getMessage());
    }

    @Test
    void missingSettingIsNamed() throws Exception {
        Path file = folder.resolve("db.properties");
        Files.writeString(file, "db.url=x\ndb.user=dbsim_app\n");
        DatabaseException e = assertThrows(DatabaseException.class, () -> DbConfig.load(file));
        assertTrue(e.getMessage().contains("db.password"), e.getMessage());
    }

    @Test
    void passwordIsNotPrinted() {
        assertFalse(new DbConfig("url", "user", "secret").toString().contains("secret"));
    }
}
