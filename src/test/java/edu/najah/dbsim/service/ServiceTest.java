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
             PreparedStatement deleteAnomalies = connection.prepareStatement("""
                     DELETE FROM anomaly WHERE anomaly_id IN (
                         SELECT m.anomaly_id
                         FROM anomaly_member m JOIN execution e ON e.execution_id = m.execution_id
                         WHERE e.started_by = ?)""");
             PreparedStatement delete = connection.prepareStatement("DELETE FROM app_user WHERE user_id = ?")) {
            for (int id : userIds) {
                deleteAnomalies.setInt(1, id);
                deleteAnomalies.executeUpdate();
                delete.setInt(1, id);
                delete.executeUpdate();
            }
        }
        jpa.close();
    }

    AppUser newStudent() {
        return newStudent("Test Student");
    }

    AppUser newStudent(String name) {
        AppUser user = auth.register(name, "Test." + System.nanoTime() + "@Example.com", "password1");
        userIds.add(user.getUserId());
        return user;
    }

    AppUser sampleUser(String email) {
        return auth.login(email, "Dbsim2026!");
    }
}
