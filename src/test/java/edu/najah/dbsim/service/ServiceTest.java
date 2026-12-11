package edu.najah.dbsim.service;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.db.TestDatabase;
import edu.najah.dbsim.model.AppUser;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

/** Opens the services. The users that a test registers are deleted after it, with everything they made. */
abstract class ServiceTest {

    Database database;
    Jpa jpa;
    AuthService auth;
    SimulationService simulations;
    RunService runs;
    RunQueries runQueries;
    AuditService audits;
    private final List<Integer> userIds = new ArrayList<>();

    @BeforeEach
    void open() {
        database = TestDatabase.open();
        jpa = new Jpa(TestDatabase.config());
        auth = new AuthService(jpa);
        simulations = new SimulationService(jpa);
        runs = new RunService(jpa, database);
        runQueries = new RunQueries(database);
        audits = new AuditService(jpa, database);
    }

    @AfterEach
    void close() throws Exception {
        if (jpa == null) {
            return;
        }
        try (Connection connection = database.connect();
             PreparedStatement delete = connection.prepareStatement("DELETE FROM app_user WHERE user_id = ?")) {
            for (int id : userIds) {
                delete.setInt(1, id);
                delete.executeUpdate();
            }
        }
        jpa.close();
    }

    AppUser newStudent() {
        AppUser user = auth.register("Test Student", "Test." + System.nanoTime() + "@Example.com", "password1");
        userIds.add(user.getUserId());
        return user;
    }

    AppUser sampleUser(String email) {
        return auth.login(email, "Dbsim2026!");
    }
}
